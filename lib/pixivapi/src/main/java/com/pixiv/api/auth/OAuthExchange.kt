package com.pixiv.api.auth

import ceui.pixiv.login.PixivOAuthClient
import ceui.pixiv.login.PixivOAuthResult
import com.pixiv.api.model.AccountResponse

// 授权码和刷新令牌都必须先从响应中还原完整账号，再交给宿主按登录代次提交。
abstract class OAuthExchange<R : Any> internal constructor(
    protected val oauthClient: PixivOAuthClient,
    private val invalidResponse: () -> PixivAuthResult.Failure = {
        PixivAuthResult.Failure.ServerRejected(400, "parse rawBody failed", null)
    },
) {
    abstract fun result(value: PixivAuthResult): R

    suspend fun exchangeCode(code: String, verifier: String): R =
        result(parseLogin(oauthClient.exchangeCodeSuspend(code, verifier)))

    suspend fun loginWithRefreshToken(token: String): R =
        result(parseLogin(oauthClient.refreshTokenSuspend(token.trim())))

    protected fun parseLogin(result: PixivOAuthResult): PixivAuthResult =
        when (result) {
            is PixivOAuthResult.Success -> result.account()?.let { PixivAuthResult.Success(it) }
                ?: invalidResponse()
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
        data object Denied : Failure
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
