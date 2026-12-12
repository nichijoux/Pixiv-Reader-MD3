package com.pixiv.api.auth

import android.net.Uri
import ceui.pixiv.login.PixivOAuthClient
import ceui.pixiv.login.PixivOAuthResult
import com.pixiv.api.model.AccountResponse
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Token 刷新器：密钥/签名/PKCE 由 pixiv-login 库处理，同会话合并刷新并丢弃跨会话结果。
 */
class AuthRefresher internal constructor(
    private val session: SessionManager,
    private val onInvalidRefreshToken: () -> Unit = {},
    private val refreshToken: suspend (String) -> PixivOAuthResult,
) {
    constructor(
        oauthClient: PixivOAuthClient,
        session: SessionManager,
        onInvalidRefreshToken: () -> Unit = {},
    ) : this(session, onInvalidRefreshToken, { oauthClient.refreshTokenSuspend(it) })

    private val mutex = Mutex()

    /** 返回 "Bearer xxx"，失败返回 null */
    suspend fun refreshAndGetBearer(
        tokenForThisRequest: String?,
        expectedSession: SessionSnapshot = session.snapshot(),
    ): String? = mutex.withLock {
        val current = session.snapshot()
        if (current.generation != expectedSession.generation) return@withLock null
        if (current.bearer.isNotEmpty() && current.bearer != tokenForThisRequest) {
            return@withLock current.bearer
        }
        val token = current.account?.refresh_token ?: return@withLock null
        when (val result = refreshToken(token)) {
            is PixivOAuthResult.Success -> {
                val r = result.response
                val applied = session.applyTokenRefresh(
                    expected = current,
                    accessToken = r.accessToken,
                    refreshToken = r.refreshToken,
                    expiresIn = r.expiresIn,
                )
                if (applied) "Bearer ${r.accessToken}" else null
            }
            is PixivOAuthResult.Failure -> {
                if (result is PixivOAuthResult.Failure.ServerRejected &&
                    result.httpCode == 400 &&
                    result.message.contains("Invalid refresh token") &&
                    session.logoutIfCurrent(current)
                ) {
                    onInvalidRefreshToken()
                }
                null
            }
        }
    }

    /** 供 OkHttp 拦截器使用：intercept() 是阻塞方法，不能直接调 suspend。 */
    fun refreshAndGetBearerBlocking(
        tokenForThisRequest: String?,
        expectedSession: SessionSnapshot = session.snapshot(),
    ): String? = runBlocking { refreshAndGetBearer(tokenForThisRequest, expectedSession) }
}

/**
 * PKCE 登录门面：clientId / clientSecret / 回调 scheme 全取自 pixiv-login 库的
 * `PixivOAuthConfig.PIXIV_ANDROID`，不要硬编码。
 */
class PixivOAuth(
    private val oauthClient: PixivOAuthClient,
) {

    fun startLoginUrl(): String = oauthClient.startLogin()

    fun startProvisionalAccountUrl(): String = oauthClient.startProvisionalAccount()

    fun isOAuthCallback(uri: Uri): Boolean = oauthClient.isOAuthCallback(uri)

    /** 库只给 rawBody，需反序列化成本库 [AccountResponse] 才能交给 SessionManager。 */
    suspend fun handleCallback(uri: Uri): PixivAuthResult = withContext(Dispatchers.IO) {
        parseLogin(oauthClient.handleCallback(uri))
    }

    suspend fun loginWithRefreshToken(token: String): PixivAuthResult =
        parseLogin(oauthClient.refreshTokenSuspend(token.trim()))

    private fun parseLogin(result: PixivOAuthResult): PixivAuthResult =
        when (result) {
            is PixivOAuthResult.Success -> {
                val account = runCatching {
                    Gson().fromJson(result.rawBody, AccountResponse::class.java)
                }.getOrNull()
                if (account != null && !account.access_token.isNullOrBlank() &&
                    !account.refresh_token.isNullOrBlank() && (account.user?.id ?: 0L) > 0L
                ) {
                    PixivAuthResult.Success(account)
                } else {
                    PixivAuthResult.Failure.ServerRejected(400, "parse rawBody failed", null)
                }
            }
            is PixivOAuthResult.Failure -> when (result) {
                is PixivOAuthResult.Failure.MissingCode ->
                    PixivAuthResult.Failure.MissingCode
                is PixivOAuthResult.Failure.MissingVerifier ->
                    PixivAuthResult.Failure.MissingVerifier
                is PixivOAuthResult.Failure.ServerRejected ->
                    PixivAuthResult.Failure.ServerRejected(result.httpCode, result.message, result.cause)
                is PixivOAuthResult.Failure.NetworkError ->
                    PixivAuthResult.Failure.NetworkError(result.cause ?: RuntimeException(result.message))
            }
        }
}

sealed interface PixivAuthResult {
    data class Success(val account: AccountResponse) : PixivAuthResult

    sealed interface Failure : PixivAuthResult {
        data object MissingCode : Failure
        data object MissingVerifier : Failure
        data class ServerRejected(
            val httpCode: Int,
            val message: String,
            val cause: Throwable?,
        ) : Failure
        data class NetworkError(val cause: Throwable) : Failure
    }
}
