package com.pixiv.reader.core.network.session

import android.net.Uri
import android.webkit.CookieManager
import com.pixiv.api.PixivApi
import com.pixiv.api.auth.PixivAuthResult
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.model.AccountResponse
import com.pixiv.reader.core.network.fanbox.FanboxWebBridge
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.feed.FeedSnapshotStore
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 会话失效事件：携带失效前的账号 ID，防异步清理误伤新登录账号刚发起的后台下载。 */
data class SessionInvalidationEvent(
    val accountId: Long,
    val explicitLogout: Boolean,
)

@Singleton
class SessionRepository @Inject constructor(
    private val repository: PixivRepository,
    private val sessionEvents: SessionEvents,
    private val favoriteActions: FavoriteActions,
    private val fanboxWebBridge: FanboxWebBridge,
    private val feedSnapshotStore: FeedSnapshotStore,
) {

    private val pixivApi: PixivApi get() = repository.pixivApi
    private val _activeUid = MutableStateFlow(pixivApi.session.loggedInUid)
    val activeUid = _activeUid.asStateFlow()
    private val _generation = MutableStateFlow(session.snapshot().generation)
    val generation = _generation.asStateFlow()

    fun otherAccounts() = session.savedAccounts().filter { it.id != session.loggedInUid }

    /** 会话失效事件流：带失效账号 ID 与是否主动登出；供 app 层精确中止旧账号后台下载。 */
    private val _logoutEvents = MutableSharedFlow<SessionInvalidationEvent>(extraBufferCapacity = 4)
    val logoutEvents: SharedFlow<SessionInvalidationEvent> = _logoutEvents.asSharedFlow()

    /** 进程级作用域：不随页面销毁取消。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        scope.launch {
            sessionEvents.invalidations.collect { invalidated ->
                synchronized(repository) {
                    if (invalidated == session.snapshot().generation && !session.isLoggedIn) {
                        publishAccount(explicit = false)
                    }
                }
            }
        }
    }

    private val pending = MutableStateFlow<LoginReply?>(null)
    val loginCallbacks: Flow<Unit> = pending.filterNotNull().map { }
    private val verifier get() = repository.verifierStore
    val session: SessionManager get() = pixivApi.session
    val currentUser: AccountResponse? get() = session.currentUser

    @Volatile
    var webSsoCompleted: Boolean = false
        private set

    fun buildLoginUrl() = beginLogin { pixivApi.oauth.startLoginUrl() }

    fun buildProvisionalAccountUrl() = beginLogin { pixivApi.oauth.startProvisionalAccountUrl() }

    fun webLoginUrl() = beginLogin(webOnly = true) { pixivApi.oauth.startLoginUrl() }

    private fun beginLogin(webOnly: Boolean = false, build: () -> String): String {
        pending.value = null
        return verifier.start(session.loggedInUid, webOnly, build)
    }

    fun onOAuthCallback(uri: Uri) {
        when (val reply = verifier.reply(session.loggedInUid, uri.toString())) {
            null -> return
            LoginReply.Web -> webSsoCompleted = true
            else -> pending.value = reply
        }
    }

    fun cancelLogin() {
        verifier.clear()
        pending.value = null
    }

    suspend fun processLogin(): PixivAuthResult? {
        return when (val reply = pending.getAndUpdate { null }) {
            null, LoginReply.Web -> null
            LoginReply.Denied -> PixivAuthResult.Failure.Denied
            LoginReply.Missing -> PixivAuthResult.Failure.MissingVerifier
            LoginReply.Invalid -> PixivAuthResult.Failure.MissingCode
            is LoginReply.Exchange -> login { it.oauth.exchangeCode(reply.code, reply.verifier) }.also {
                if (it is PixivAuthResult.Success) webSsoCompleted = true
            }
        }
    }

    suspend fun loginWithRefreshToken(token: String): PixivAuthResult? {
        cancelLogin()
        return login { it.oauth.loginWithRefreshToken(token) }
    }

    private suspend fun login(exchange: suspend (PixivApi) -> PixivAuthResult): PixivAuthResult? {
        val connections = repository.connections
        val active = connections.active.value
        val result = exchange(active.api)
        val account = (result as? PixivAuthResult.Success)?.account
        return result.takeIf { connections.completeLogin(active.owner, account) { publishAccount() } }
    }

    fun switchAccount(uid: Long) = synchronized(repository) {
        if (repository.connections.activate(uid)) publishAccount()
    }

    fun logout() = synchronized(repository) {
        repository.connections.logout()
        publishAccount()
    }

    private fun publishAccount(explicit: Boolean = true) {
        val previous = _activeUid.value
        val uid = session.loggedInUid
        cancelLogin()
        favoriteActions.clearSessionOverrides()
        scope.launch { feedSnapshotStore.clearAll() }
        if (uid == 0L || previous > 0L && previous != uid) {
            webSsoCompleted = false
            fanboxWebBridge.release()
            clearWebCookies()
            if (previous > 0L) _logoutEvents.tryEmit(SessionInvalidationEvent(previous, explicit))
        }
        _activeUid.value = uid
        _generation.value = session.snapshot().generation
    }

    private fun clearWebCookies() {
        // FANBOX / COMIC 网页侧用的是 WebView Cookie 体系，与 OAuth token 独立：
        // 不清 Cookie 会导致切换账号后仍沿用上一个账号的网页身份
        runCatching {
            CookieManager.getInstance().apply {
                removeAllCookies(null)
                flush()
            }
        }
    }
}
