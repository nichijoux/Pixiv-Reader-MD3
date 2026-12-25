package com.pixiv.api.auth

import android.net.Uri
import ceui.pixiv.login.PixivOAuthClient
import ceui.pixiv.login.PixivOAuthResult
import com.pixiv.api.model.AccountResponse
import com.google.gson.Gson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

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

    suspend fun exchangeCode(code: String, verifier: String): PixivAuthResult =
        parseLogin(oauthClient.exchangeCodeSuspend(code, verifier))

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
