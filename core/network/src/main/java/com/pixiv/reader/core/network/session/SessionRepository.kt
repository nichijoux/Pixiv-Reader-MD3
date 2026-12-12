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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 会话失效事件：携带失效前的账号 ID，防异步清理误伤新登录账号刚发起的后台下载。 */
data class SessionInvalidationEvent(
    val accountId: Long,
    val explicitLogout: Boolean,
)

/**
 * 会话仓库：登录态可观察化 + OAuth 回调桥接。
 * [pendingOAuthUri] 由 MainActivity 写入，Auth 页 VM 消费后调 [processLogin] 换 token。
 */
@Singleton
class SessionRepository @Inject constructor(
    private val repository: PixivRepository,
    private val sessionEvents: SessionEvents,
    private val favoriteActions: FavoriteActions,
    private val fanboxWebBridge: FanboxWebBridge,
    private val feedSnapshotStore: FeedSnapshotStore,
) {

    private val pixivApi: PixivApi get() = repository.pixivApi
    private val _isLoggedIn = MutableStateFlow(pixivApi.session.isLoggedIn)
    val isLoggedIn: StateFlow<Boolean> = _isLoggedIn.asStateFlow()

    private val _activeUid = MutableStateFlow(pixivApi.session.loggedInUid)
    val activeUid = _activeUid.asStateFlow()

    fun otherAccounts() = session.savedAccounts().filter { it.id != session.loggedInUid }

    /** 会话失效事件流：带失效账号 ID 与是否主动登出；供 app 层精确中止旧账号后台下载。 */
    private val _logoutEvents = MutableSharedFlow<SessionInvalidationEvent>(extraBufferCapacity = 4)
    val logoutEvents: SharedFlow<SessionInvalidationEvent> = _logoutEvents.asSharedFlow()

    /** 进程级作用域：不随页面销毁取消。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    init {
        scope.launch {
            sessionEvents.invalidations.collect {
                // 拦截器已清空底层会话，同步清理登录态与会话派生缓存，避免跨账号残留。
                val loggedIn = pixivApi.session.isLoggedIn
                _isLoggedIn.value = loggedIn
                if (!loggedIn) {
                    val invalidatedUid = _activeUid.value
                    _activeUid.value = 0L
                    clearSessionState()
                    clearWebCookies()
                    if (invalidatedUid > 0L) {
                        _logoutEvents.tryEmit(SessionInvalidationEvent(invalidatedUid, explicitLogout = false))
                    }
                }
            }
        }
    }

    private val _pendingOAuthUri = MutableStateFlow<Uri?>(null)
    val pendingOAuthUri: StateFlow<Uri?> = _pendingOAuthUri.asStateFlow()

    val session: SessionManager get() = pixivApi.session

    val currentUser: AccountResponse? get() = pixivApi.session.currentUser

    private var webOnly = false

    fun buildLoginUrl(): String {
        webOnly = false
        return pixivApi.oauth.startLoginUrl()
    }

    fun buildProvisionalAccountUrl(): String {
        webOnly = false
        return pixivApi.oauth.startProvisionalAccountUrl()
    }

    fun isOAuthCallback(uri: Uri): Boolean = pixivApi.oauth.isOAuthCallback(uri)

    fun onOAuthCallback(uri: Uri) {
        // 生态入口的 SSO 回调不能留给之后打开的添加账号页消费。
        if (!webOnly) _pendingOAuthUri.value = uri
        webOnly = false
        markWebSsoCompleted()
    }

    fun clearPendingCallback() {
        _pendingOAuthUri.value = null
    }

    /**
     * 浏览器 SSO 完成标记（会话级）：生态入口首次点击先经系统浏览器完成 pixiv 网页登录，
     * 回调唤起本 app 时置位；单例跨线程读写，用 @Volatile 保证可见性。
     */
    @Volatile
    var webSsoCompleted: Boolean = false
        private set

    fun webLoginUrl(): String {
        webOnly = true
        return pixivApi.oauth.startLoginUrl()
    }

    fun markWebSsoCompleted() {
        webSsoCompleted = true
    }

    suspend fun processLogin(uri: Uri): PixivAuthResult {
        val result = pixivApi.oauth.handleCallback(uri)
        _pendingOAuthUri.value = null
        return finishLogin(result)
    }

    suspend fun loginWithRefreshToken(token: String): PixivAuthResult =
        finishLogin(pixivApi.oauth.loginWithRefreshToken(token))

    private fun finishLogin(result: PixivAuthResult): PixivAuthResult {
        if (result is PixivAuthResult.Success) {
            session.saveSession(result.account)
            publishAccount()
        }
        return result
    }

    fun switchAccount(uid: Long) {
        if (session.switchAccount(uid)) publishAccount()
    }

    private fun publishAccount() {
        val previous = _activeUid.value
        if (previous > 0L && previous != session.loggedInUid) {
            clearSessionState()
            clearWebCookies()
            _logoutEvents.tryEmit(SessionInvalidationEvent(previous, explicitLogout = true))
        } else {
            favoriteActions.clearSessionOverrides()
            scope.launch { feedSnapshotStore.clearAll() }
        }
        _activeUid.value = session.loggedInUid
        _isLoggedIn.value = true
    }

    /** 主动登出：清会话、WebView Cookie 与会话派生缓存。 */
    fun logout() {
        val loggedOutUid = _activeUid.value
        pixivApi.session.logout()
        _activeUid.value = 0L
        _isLoggedIn.value = false
        clearSessionState()
        if (loggedOutUid > 0L) {
            _logoutEvents.tryEmit(SessionInvalidationEvent(loggedOutUid, explicitLogout = true))
        }
        clearWebCookies()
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

    private fun clearSessionState() {
        _pendingOAuthUri.value = null
        webSsoCompleted = false
        favoriteActions.clearSessionOverrides()
        fanboxWebBridge.release()
        scope.launch { feedSnapshotStore.clearAll() }
    }
}
