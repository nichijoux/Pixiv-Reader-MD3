package com.pixiv.api.auth

import ceui.pixiv.login.PixivOAuthClient
import ceui.pixiv.login.PixivOAuthResult
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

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
