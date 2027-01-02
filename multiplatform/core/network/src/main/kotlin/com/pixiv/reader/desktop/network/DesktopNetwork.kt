package com.pixiv.reader.desktop.network

import com.pixiv.reader.core.network.translate.TextTranslator
import javax.imageio.ImageIO
import javax.imageio.stream.MemoryCacheImageInputStream
import com.pixiv.reader.core.network.session.PixivWebSession
import com.pixiv.reader.core.network.session.AccountLogin
import com.pixiv.reader.core.network.download.PixivImages
import com.pixiv.api.auth.DesktopOAuth
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.api.auth.DesktopOAuthFailure
import com.pixiv.reader.shared.SignInFailure
import com.pixiv.reader.shared.SignInProblem
import kotlinx.coroutines.CancellationException
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.network.session.SiteSessions
import com.pixiv.reader.core.network.session.WebSite
import com.pixiv.reader.core.network.SiteCalls
import com.pixiv.reader.core.network.AppRequests
import com.pixiv.reader.core.network.session.ConnectionOwner
import com.pixiv.reader.core.network.session.SessionChange
import com.pixiv.reader.core.network.session.SessionConnections
import com.pixiv.api.auth.SimpleSessionManager
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.model.User
import com.pixiv.api.network.PixivClient
import com.pixiv.api.network.PixivClientBundle
import com.pixiv.api.network.PixivWebApi
import com.pixiv.api.network.PixivLang
import com.pixiv.reader.core.common.config.AppLanguage
import com.pixiv.api.network.PixivNetwork
import com.pixiv.reader.core.data.SeriesCaches
import com.pixiv.reader.shared.Accounts
import com.pixiv.reader.shared.Book
import com.pixiv.reader.shared.BookSource
import com.pixiv.reader.shared.Catalog
import com.pixiv.reader.shared.Identity
import com.pixiv.reader.shared.MediaSource
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.core.network.session.NetworkSettings
import com.pixiv.reader.shared.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Path
import java.util.Locale

internal fun DesktopOAuthFailure.signInProblem(): SignInProblem = when (problem) {
    DesktopOAuthFailure.Problem.DENIED -> SignInProblem.DENIED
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
    private val sites = SiteSessions()
    private val connections = SessionConnections(session, this, PixivNetwork(), ::buildConnection, ::publish)
    val connection = connections.active
    @Volatile var sources = DesktopSources(connection.value)
        private set
    private val sessions = MutableStateFlow(current())
    override val state = sessions.asStateFlow()

    private fun current() = SessionState(
        active = session.currentUser?.user?.identity(),
        accounts = session.savedAccounts().map { it.identity() },
        generation = session.snapshot().generation,
        persistent = store.persistent,
        connectionVersion = sources.connection.version,
        webVersion = sites[WebSite.PIXIV], fanboxVersion = sites[WebSite.FANBOX],
    )

    private fun buildConnection(owner: ConnectionOwner): DesktopConnection {
        val generation = owner.revision.generation
        val web = sites.observe(WebSite.PIXIV, generation, store.getCookie())
        sites.observe(WebSite.FANBOX, generation, store.fanboxCookie())
        val pinned = owner.pinned { sites[WebSite.PIXIV] == web }
        val clients = buildClients(pinned, owner.network, owner.invalidated)
        return DesktopConnection(owner, session.isPremium, clients, store)
    }

    private fun publish(next: DesktopConnection, change: SessionChange) {
        if (change == SessionChange.NETWORK) sources.connection = next
        else sources = DesktopSources(next)
        sessions.value = current()
    }

    @Synchronized override fun applyNetwork(preferences: Preferences, generation: Long) {
        if (generation != session.snapshot().generation) return
        val next = configuration(preferences)
        val language = AppLanguage.from(preferences.language)
        PixivLang.code = AppLanguage.requestCode(if (language == AppLanguage.SYSTEM) systemLanguage else language)
        connections.configure(next)
    }

    private val login = AccountLogin(
        connections, loginClient, account = { it }, discard = store.attempts::cancel,
        context = Dispatchers.IO, storageError = { SignInFailure(SignInProblem.STORAGE) },
    )

    override suspend fun authorize(create: Boolean) {
        login.withClient { auth ->
            val attempt = loginClient(auth).start(create)
            synchronized(this@DesktopNetwork) {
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
        } ?: throw SignInFailure(SignInProblem.SESSION)
    }

    override suspend fun completeAuthorization(callback: String) = exchange {
        login.callback { store.attempts.reply(callback) }
    }

    override suspend fun loginWithToken(token: String) {
        require(token.isNotBlank())
        exchange { login.token(token) }
    }

    private suspend fun exchange(request: suspend () -> AccountResponse?) {
        try {
            request() ?: throw SignInFailure(SignInProblem.SESSION)
        } catch (failure: SignInFailure) {
            throw failure
        } catch (failure: DesktopOAuthFailure) {
            throw SignInFailure(failure.signInProblem())
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            throw SignInFailure(SignInProblem.RESPONSE)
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
            check(connections.activate(uid))
        }
    }

    override suspend fun logout() = mutateAccount {
        connections.logout()
    }

    override fun sourceKey(uid: Long) = store.sourceKey(uid)

    override suspend fun saveSourceKey(uid: Long, value: String) = mutateAccount {
        store.saveSourceKey(uid, value)
        sessions.value = current()
    }

    override suspend fun setWebCookie(value: String, fanbox: Boolean) = mutateAccount {
        val active = connection.value
        check(active.isCurrent() && active.uid > 0)
        val cookie = value.trim()
        val old = if (fanbox) active.fanboxCookie() else active.webCookie()
        if (cookie != old) {
            store.saveCookie(cookie, fanbox)
            val site = if (fanbox) WebSite.FANBOX else WebSite.PIXIV
            sites.observe(site, active.generation, cookie)
            active.replaceCookie(cookie, site)
            sessions.value = current()
        }
    }

    companion object {
        fun validate(preferences: Preferences) {
            configuration(preferences)
        }

        private fun configuration(preferences: Preferences) = settings(preferences).build()

        suspend fun probe(preferences: Preferences) = settings(preferences).probeTargets(::decodeProbeImage)

        private fun settings(preferences: Preferences) = NetworkSettings(preferences.networkForm())
    }
}

private fun decodeProbeImage(bytes: ByteArray) = MemoryCacheImageInputStream(bytes.inputStream()).use { input ->
    val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return@use false
    try {
        reader.input = input
        reader.getWidth(0) in 1..1024 && reader.getHeight(0) in 1..1024 && reader.read(0) != null
    } finally {
        reader.dispose()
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

        override suspend fun readForExport(id: Long) = connection.books.readForExport(id)

        override fun convert(document: NovelDocument, mode: Int, checkActive: () -> Unit) =
            connection.books.convert(document, mode, checkActive)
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
    internal val owner: ConnectionOwner,
    val premium: Boolean,
    internal val clients: PixivClientBundle,
    store: AccountStore,
) : AutoCloseable, SiteCalls by owner {
    internal val revision get() = owner.revision
    internal val network get() = owner.network
    val uid get() = owner.uid
    val generation get() = revision.generation
    val version get() = revision.connection
    internal val app = AppRequests(clients.appApi, owner, owner.uid)
    internal val oauth = DesktopOAuth(clients.oauthClient)
    private val translator = lazy {
        TextTranslator.forAccount(owner, store.translation(uid)) { store.saveTranslation(uid, it) }
    }
    internal val translations get() = translator.value.client
    internal val comics by lazy { DesktopSites(this) }
    @Volatile internal var fanbox = DesktopSites(this, store.fanboxCookie())
        private set
    @Volatile internal var web = site(store.getCookie(), clients.webApi)
        private set
    private val searchClient = lazy { SourceSearch(network) }
    internal val search by searchClient
    internal val seriesCaches = SeriesCaches(generation, { app }, ::isCurrent)
    val catalog: Catalog = DesktopCatalog { this }
    val books: BookSource = DesktopBooks(this)
    val media: MediaSource = PixivImages(clients.imageClient, ::isCurrent)

    internal fun currentAccount() = owner.currentAccount()
    internal fun isCurrent() = owner.isCurrent()

    internal fun webCookie() = web.cookie.also { requireCurrent() }
    internal fun fanboxCookie() = fanbox.cookie.also { requireCurrent() }

    internal fun replaceCookie(value: String, site: WebSite) {
        if (site == WebSite.FANBOX) {
            val old = fanbox
            fanbox = DesktopSites(this, value)
            old.close()
        } else {
            val old = web
            web = site(value)
            old.close()
        }
    }

    private fun site(cookie: String, initial: PixivWebApi? = null): PixivWebSession {
        lateinit var next: PixivWebSession
        val api = initial ?: PixivClient.buildWebApi(network) {
            requireCurrent()
            if (web !== next) throw IOException("Cookie changed")
            cookie
        }
        next = PixivWebSession(owner, clients.appApi, api, { cookie }) { if (web === next) 0L else null }
        return next
    }

    internal fun requireCurrent() = owner.requireCurrent()

    override fun close() {
        owner.close()
        fanbox.close()
        web.close()
        if (searchClient.isInitialized()) search.close()
        if (translator.isInitialized()) translator.value.cancelRequests()
        clients.close()
    }
}
