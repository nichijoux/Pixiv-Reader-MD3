package com.pixiv.reader.desktop.network

import com.pixiv.api.auth.DesktopOAuth
import com.pixiv.api.auth.DesktopOAuthFailure
import com.pixiv.reader.shared.SignInFailure
import com.pixiv.reader.shared.SignInProblem
import kotlinx.coroutines.CancellationException
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.auth.SimpleSessionManager
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.model.User
import com.pixiv.api.network.PixivClientBundle
import com.pixiv.api.network.PixivLang
import com.pixiv.api.network.PixivNetwork
import com.pixiv.reader.shared.Accounts
import com.pixiv.reader.shared.Identity
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.core.network.session.NetworkSettings
import com.pixiv.reader.shared.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Path
import java.util.Locale

private class PinnedSession(private val delegate: SessionManager, private val owner: Long) :
    SessionManager by delegate {
    override fun snapshot() = delegate.snapshot().also {
        if (it.generation != owner) throw IOException("Session changed")
    }

    override fun cookie(): String {
        val value = delegate.cookie()
        snapshot()
        return value
    }
}

internal fun DesktopOAuthFailure.signInProblem(): SignInProblem = when (problem) {
    DesktopOAuthFailure.Problem.INVALID_CALLBACK -> SignInProblem.CALLBACK
    DesktopOAuthFailure.Problem.NO_VERIFIER -> SignInProblem.NO_PENDING
    DesktopOAuthFailure.Problem.REJECTED -> when (httpStatus) {
        403 -> SignInProblem.DENIED
        429 -> SignInProblem.RATE_LIMIT
        in 500..599 -> SignInProblem.SERVER
        else -> SignInProblem.REJECTED
    }
    DesktopOAuthFailure.Problem.DNS -> SignInProblem.DNS
    DesktopOAuthFailure.Problem.TLS -> SignInProblem.TLS
    DesktopOAuthFailure.Problem.TIMEOUT -> SignInProblem.TIMEOUT
    DesktopOAuthFailure.Problem.NETWORK -> SignInProblem.NETWORK
    DesktopOAuthFailure.Problem.RESPONSE -> SignInProblem.RESPONSE
}

private fun User.identity() = Identity(id, name.orEmpty(), profile_image_urls?.best())

/** 按登录代次固定客户端，防止旧页面发起的分页或收藏使用新账号。 */
class DesktopNetwork internal constructor(
    private val store: AccountStore,
    private val loginClient: (DesktopConnection) -> DesktopOAuth = { it.oauth },
    private val openBrowser: (String) -> Unit,
) : Accounts {
    constructor(directory: Path, openBrowser: (String) -> Unit) :
        this(AccountStore(secretStorage(directory), directory.resolve("auth-invalid")), openBrowser = openBrowser)

    private val session = SimpleSessionManager(store).apply { restore() }
    private val systemLanguage = Locale.getDefault().toLanguageTag()
    private val mutation = Mutex()
    private val sessions = MutableStateFlow(current())
    override val state = sessions.asStateFlow()
    private var network = PixivNetwork()
    private val changes = MutableStateFlow(buildConnection())
    val connection = changes.asStateFlow()

    private fun current() = SessionState(
        active = session.currentUser?.user?.identity(),
        accounts = session.savedAccounts().map { it.identity() },
        generation = session.snapshot().generation,
        persistent = store.persistent,
    )

    private fun buildConnection(): DesktopConnection {
        val snapshot = session.snapshot()
        val owner = PinnedSession(session, snapshot.generation)
        val clients = DesktopOAuth.buildClients(owner, network) { publish() }
        return DesktopConnection(snapshot.generation, snapshot.account?.user?.id ?: 0, session.isPremium, clients,
            network, store, { session.snapshot().generation == snapshot.generation }, owner::cookie, {
                val cookie = store.fanboxCookie()
                owner.snapshot()
                cookie
            })
    }

    @Synchronized private fun publish() {
        val old = changes.value
        changes.value = buildConnection()
        sessions.value = current()
        old.close()
    }

    @Synchronized fun applyNetwork(preferences: Preferences) {
        PixivLang.code = when (preferences.language) {
            "zh" -> "zh-CN"
            "zh-TW" -> "zh-TW"
            "ja" -> "ja"
            "en" -> "en"
            else -> systemLanguage
        }
        val next = configuration(preferences)
        if (next != network) {
            network = next
            publish()
        }
    }

    override suspend fun authorize(create: Boolean) = withContext(Dispatchers.IO) {
        mutation.withLock {
            val attempt = loginClient(changes.value).start(create)
            store.begin(attempt.verifier)
            sessions.value = current()
            try {
                openBrowser(attempt.url)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                store.begin(null)
                throw SignInFailure(SignInProblem.BROWSER)
            }
        }
    }

    override suspend fun completeAuthorization(callback: String) {
        val code = DesktopOAuth.callbackCode(callback) ?: throw SignInFailure(SignInProblem.CALLBACK)
        login { auth ->
            val verifier = store.consume() ?: throw SignInFailure(SignInProblem.NO_PENDING)
            auth.complete(code, verifier)
        }
    }

    override suspend fun loginWithToken(token: String) {
        require(token.isNotBlank())
        login { auth -> auth.refresh(token) }
    }

    private suspend fun login(exchange: suspend (DesktopOAuth) -> AccountResponse) = withContext(Dispatchers.IO) {
        mutation.withLock {
            val auth = changes.value
            val account = try {
                exchange(loginClient(auth))
            } catch (e: SignInFailure) {
                throw e
            } catch (e: DesktopOAuthFailure) {
                throw SignInFailure(e.signInProblem())
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                throw SignInFailure(SignInProblem.RESPONSE)
            }
            if (!auth.isCurrent()) throw SignInFailure(SignInProblem.SESSION)
            try {
                store.begin(null)
                session.saveSession(account)
                publish()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                throw SignInFailure(SignInProblem.STORAGE)
            }
        }
    }

    override suspend fun activate(uid: Long) = withContext(Dispatchers.IO) {
        mutation.withLock {
            if (session.loggedInUid != uid) {
                store.begin(null)
                check(session.switchAccount(uid))
                publish()
            }
        }
    }

    override suspend fun logout() = withContext(Dispatchers.IO) {
        mutation.withLock {
            session.logout()
            publish()
        }
    }

    override fun sourceKey(uid: Long) = store.sourceKey(uid)

    override suspend fun saveSourceKey(uid: Long, value: String) = withContext(Dispatchers.IO) {
        mutation.withLock {
            store.saveSourceKey(uid, value)
            sessions.value = current()
        }
    }

    override suspend fun setWebCookie(value: String, fanbox: Boolean) = withContext(Dispatchers.IO) {
        mutation.withLock {
            store.saveCookie(value.trim(), fanbox)
            publish()
        }
    }

    companion object {
        fun validate(preferences: Preferences) {
            configuration(preferences)
        }

        private fun configuration(preferences: Preferences) = settings(preferences).build()

        suspend fun probe(preferences: Preferences) = settings(preferences).probeTargets()

        private fun settings(preferences: Preferences) = NetworkSettings(
            imageHost = preferences.mirror.trim().lowercase(),
            proxyMode = when {
                preferences.proxyHost.isBlank() -> "system"
                preferences.socks -> "socks"
                else -> "http"
            },
            proxyHost = preferences.proxyHost.trim(), proxyPort = preferences.proxyPort.toString(),
        )
    }
}

class DesktopConnection internal constructor(
    val generation: Long,
    val uid: Long,
    val premium: Boolean,
    internal val clients: PixivClientBundle,
    internal val network: PixivNetwork,
    store: AccountStore,
    private val current: () -> Boolean,
    internal val webCookie: () -> String,
    internal val fanboxCookie: () -> String,
) : AutoCloseable {
    @Volatile private var closed = false
    internal val oauth = DesktopOAuth(clients.oauthClient)
    private val translator = lazy { DesktopTranslations(uid, store, network, ::isCurrent) }
    internal val translations by translator
    internal val sites by lazy { DesktopSites(this) }
    private val searchClient = lazy { SourceSearch(network) }
    internal val search by searchClient
    val catalog: com.pixiv.reader.shared.Catalog = DesktopCatalog(this)
    val books: com.pixiv.reader.shared.BookSource = DesktopBooks(this)
    val media: com.pixiv.reader.shared.MediaSource = PixivImages(clients.imageClient, ::isCurrent)

    internal fun isCurrent() = !closed && current()

    override fun close() {
        closed = true
        if (searchClient.isInitialized()) search.close()
        if (translator.isInitialized()) translations.close()
        clients.imageClient.dispatcher.cancelAll()
        clients.imageClient.connectionPool.evictAll()
    }
}
