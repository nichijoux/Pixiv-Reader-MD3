package com.pixiv.reader.desktop.network

import com.pixiv.api.auth.DesktopOAuth
import com.pixiv.api.auth.DesktopOAuthFailure
import com.pixiv.reader.shared.SignInFailure
import com.pixiv.reader.shared.SignInProblem
import kotlinx.coroutines.CancellationException
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.auth.SessionSnapshot
import com.pixiv.api.auth.SimpleSessionManager
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.model.User
import com.pixiv.api.network.PixivClient
import com.pixiv.api.network.PixivClientBundle
import com.pixiv.api.network.PixivWebApi
import com.pixiv.api.network.PixivLang
import com.pixiv.api.network.PixivNetwork
import com.pixiv.reader.core.data.SeriesDetailCache
import com.pixiv.reader.shared.Accounts
import com.pixiv.reader.shared.Book
import com.pixiv.reader.shared.BookSource
import com.pixiv.reader.shared.Catalog
import com.pixiv.reader.shared.Identity
import com.pixiv.reader.shared.MediaSource
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.core.network.session.NetworkSettings
import com.pixiv.reader.core.network.session.LoginReply
import com.pixiv.reader.shared.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.job
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Path
import java.util.Locale

private class PinnedSession(
    private val delegate: SessionManager,
    private val owner: Long,
    private val lock: Any,
    private val connected: () -> Boolean,
    private val webCurrent: () -> Boolean,
) : SessionManager by delegate {
    override fun snapshot() = delegate.snapshot().also {
        if (it.generation != owner || !connected()) throw IOException("Session changed")
    }

    override fun cookie(): String = synchronized(lock) {
        val value = delegate.cookie()
        snapshot()
        if (!webCurrent()) throw IOException("Cookie changed")
        value
    }

    // 刷新和条件登出在拦截器线程提交，检查版本与写入之间不允许换连接。
    override fun applyTokenRefresh(
        expected: SessionSnapshot, accessToken: String, refreshToken: String, expiresIn: Int,
    ) = synchronized(lock) {
        connected() && expected.generation == owner &&
            delegate.applyTokenRefresh(expected, accessToken, refreshToken, expiresIn)
    }

    override fun logoutIfCurrent(expected: SessionSnapshot) = synchronized(lock) {
        connected() && expected.generation == owner && delegate.logoutIfCurrent(expected)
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
    private val buildClients: (SessionManager, PixivNetwork, () -> Unit) -> PixivClientBundle = DesktopOAuth.Companion::buildClients,
    private val openBrowser: (String) -> Unit,
) : Accounts {
    constructor(directory: Path, openBrowser: (String) -> Unit) :
        this(AccountStore(secretStorage(directory), directory.resolve("auth-invalid")), openBrowser = openBrowser)

    private val session = SimpleSessionManager(store).apply { restore() }
    private val systemLanguage = Locale.getDefault().toLanguageTag()
    private val authorization = Mutex()
    private var webVersion = 0L
    private var fanboxVersion = 0L
    private var network = PixivNetwork()
    private val changes = MutableStateFlow(buildConnection(0L))
    val connection = changes.asStateFlow()
    @Volatile var sources = DesktopSources(changes.value)
        private set
    private val sessions = MutableStateFlow(current())
    override val state = sessions.asStateFlow()

    private fun accountGeneration() = session.snapshot().generation

    private fun current() = SessionState(
        active = session.currentUser?.user?.identity(),
        accounts = session.savedAccounts().map { it.identity() },
        generation = session.snapshot().generation,
        persistent = store.persistent,
        connectionVersion = sources.connection.version, webVersion = webVersion, fanboxVersion = fanboxVersion,
    )

    private fun buildConnection(revision: Long): DesktopConnection {
        val snapshot = session.snapshot()
        val web = webVersion
        val lifetime = RequestLifetime()
        val connected = { lifetime.active && sources.connection.version == revision }
        val owner = PinnedSession(session, snapshot.generation, this, connected) { webVersion == web }
        val clients = buildClients(owner, network) {
            synchronized(this) {
                if (changes.value.generation != accountGeneration()) publish()
            }
        }
        val generation = snapshot.generation
        return DesktopConnection(generation, revision, snapshot.account?.user?.id ?: 0,
            session.isPremium, clients, network, store, lifetime, connected) { accountGeneration() == generation }
    }

    @Synchronized private fun publish() {
        val old = changes.value
        val next = buildConnection(old.version + 1)
        // 先原子切换请求和队列看到的版本，再通知观察者和取消旧连接。
        if (old.generation == next.generation) sources.connection = next
        else sources = DesktopSources(next)
        changes.value = next
        sessions.value = current()
        old.close()
    }

    @Synchronized fun applyNetwork(preferences: Preferences, generation: Long = state.value.generation) {
        if (generation != session.snapshot().generation) return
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

    // 登录交换可以等待网络，切号和登出只需与最终写入互斥。
    private suspend fun withLogin(block: suspend (DesktopConnection) -> Unit) {
        val auth = changes.value
        withContext(Dispatchers.IO) {
            authorization.withLock {
                if (!auth.isCurrent()) throw SignInFailure(SignInProblem.SESSION)
                block(auth)
            }
        }
    }

    override suspend fun authorize(create: Boolean) = withLogin { auth ->
        val attempt = loginClient(auth).start(create)
        synchronized(this) {
            if (!auth.isCurrent()) throw SignInFailure(SignInProblem.SESSION)
            store.begin(attempt.verifier)
            sessions.value = current()
        }
        try {
            currentCoroutineContext().ensureActive()
            openBrowser(attempt.url)
            currentCoroutineContext().ensureActive()
        } catch (e: CancellationException) {
            store.attempts.cancel()
            throw e
        } catch (_: Exception) {
            store.attempts.cancel()
            throw SignInFailure(SignInProblem.BROWSER)
        }
    }

    override suspend fun completeAuthorization(callback: String) {
        login { auth ->
            when (val reply = store.attempts.reply(callback)) {
                LoginReply.Invalid, LoginReply.Web -> throw SignInFailure(SignInProblem.CALLBACK)
                LoginReply.Missing -> throw SignInFailure(SignInProblem.NO_PENDING)
                LoginReply.Denied -> throw SignInFailure(SignInProblem.DENIED)
                is LoginReply.Exchange -> auth.complete(reply.code, reply.verifier)
            }
        }
    }

    override suspend fun loginWithToken(token: String) {
        require(token.isNotBlank())
        login { auth ->
            store.attempts.cancel()
            auth.refresh(token)
        }
    }

    private suspend fun login(exchange: suspend (DesktopOAuth) -> AccountResponse) = withLogin { auth ->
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
        currentCoroutineContext().ensureActive()
        synchronized(this) {
            if (!auth.isCurrent()) throw SignInFailure(SignInProblem.SESSION)
            try {
                session.saveSession(account)
                publish()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                throw SignInFailure(SignInProblem.STORAGE)
            }
        }
    }

    private suspend fun mutateAccount(block: () -> Unit) {
        val owner = sources
        withContext(Dispatchers.IO) {
            synchronized(this@DesktopNetwork) {
                ensureActive()
                check(owner.isCurrent())
                block()
            }
        }
    }

    override suspend fun activate(uid: Long) = mutateAccount {
        if (session.loggedInUid != uid) {
            store.attempts.cancel()
            check(session.switchAccount(uid))
            publish()
        }
    }

    override suspend fun logout() = mutateAccount {
        session.logout()
        publish()
    }

    override fun sourceKey(uid: Long) = store.sourceKey(uid)

    override suspend fun saveSourceKey(uid: Long, value: String) = mutateAccount {
        store.saveSourceKey(uid, value)
        sessions.value = current()
    }

    override suspend fun setWebCookie(value: String, fanbox: Boolean) = mutateAccount {
        val active = changes.value
        check(active.isCurrent() && active.uid > 0)
        val cookie = value.trim()
        val old = if (fanbox) active.fanboxCookie() else active.webCookie()
        if (cookie != old) {
            store.saveCookie(cookie, fanbox)
            if (fanbox) fanboxVersion++ else webVersion++
            active.replaceCookie(cookie, fanbox)
            sessions.value = current()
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

/** 账号内的长期持有者只在请求开始时取连接，旧账号的引用永远不会指向另一个登录代次。 */
class DesktopSources internal constructor(initial: DesktopConnection) {
    @Volatile var connection = initial
        internal set

    fun isCurrent() = connection.currentAccount()

    val catalog: Catalog = DesktopCatalog { connection }
    val books = object : BookSource {
        override suspend fun read(id: Long, source: String, conversion: Int): Book =
            connection.books.read(id, source, conversion)
    }
    val media = object : MediaSource {
        override suspend fun read(url: String, maxBytes: Int) =
            connection.let { active -> active.request { active.media.read(url, maxBytes) } }

        override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
            val active = connection
            active.request { active.media.stream(url, offset, write) }
        }
    }
}

class DesktopConnection internal constructor(
    val generation: Long,
    val version: Long,
    val uid: Long,
    val premium: Boolean,
    internal val clients: PixivClientBundle,
    internal val network: PixivNetwork,
    store: AccountStore,
    private val lifetime: RequestLifetime,
    private val connected: () -> Boolean,
    internal val currentAccount: () -> Boolean,
) : AutoCloseable {
    internal val oauth = DesktopOAuth(clients.oauthClient)
    private val translator = lazy { DesktopTranslations(uid, store, network, ::isCurrent) }
    internal val translations by translator
    internal val comics by lazy { DesktopSites(this) }
    @Volatile internal var fanbox = DesktopSites(this, store.fanboxCookie())
        private set
    @Volatile internal var web = WebSession(store.getCookie(), clients.webApi)
        private set
    private val searchClient = lazy { SourceSearch(network) }
    internal val search by searchClient
    internal val novelSeries = SeriesDetailCache()
    internal val mangaSeries = SeriesDetailCache()
    val catalog: Catalog = DesktopCatalog { this }
    val books: BookSource = DesktopBooks(this)
    val media: MediaSource = PixivImages(clients.imageClient, ::isCurrent)

    internal fun isCurrent() = connected() && currentAccount()

    internal fun webCookie() = web.cookie.also { requireCurrent() }
    internal fun fanboxCookie() = fanbox.cookie.also { requireCurrent() }

    internal fun replaceCookie(value: String, forFanbox: Boolean) {
        if (forFanbox) {
            val old = fanbox
            fanbox = DesktopSites(this, value)
            old.close()
        } else {
            val old = web
            web = WebSession(value)
            old.lifetime.close()
        }
    }

    internal inner class WebSession(val cookie: String, initial: PixivWebApi? = null) {
        val lifetime = RequestLifetime()
        val api = initial ?: PixivClient.buildWebApi(network) {
            requireCurrent()
            if (web !== this) throw IOException("Cookie changed")
            cookie
        }

        suspend fun <T> request(block: suspend WebSession.() -> T): T =
            lifetime.request { block() }.also { if (web !== this) throw IOException("Cookie changed") }
    }

    internal fun requireCurrent() {
        if (!isCurrent()) throw IOException("Connection changed")
    }

    internal suspend fun <T> request(block: suspend () -> T): T {
        requireCurrent()
        return lifetime.request(block).also { requireCurrent() }
    }

    override fun close() {
        lifetime.close()
        fanbox.close()
        web.lifetime.close()
        if (searchClient.isInitialized()) search.close()
        if (translator.isInitialized()) translations.close()
        clients.imageClient.dispatcher.cancelAll()
        clients.imageClient.connectionPool.evictAll()
    }
}

/** 每次请求有独立子作用域。连接失效时只取消该请求，外层页面、下载和用户取消仍由各自的作用域管理。 */
internal class RequestLifetime : AutoCloseable {
    private val end = Job()
    val active get() = end.isActive

    suspend fun <T> request(block: suspend () -> T): T {
        try {
            return coroutineScope {
                val request = coroutineContext.job
                val handler = end.invokeOnCompletion { request.cancel() }
                try {
                    ensureActive()
                    block().also { ensureActive() }
                } finally {
                    handler.dispose()
                }
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            if (!active) throw IOException("Connection changed")
            throw e
        }
    }

    override fun close() = end.cancel()
}
