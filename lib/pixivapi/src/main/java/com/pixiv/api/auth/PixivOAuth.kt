package com.pixiv.api.auth

import android.net.Uri
import ceui.pixiv.login.PixivOAuthClient
import com.pixiv.api.model.AccountResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * PKCE 登录门面：clientId / clientSecret / 回调 scheme 全取自 pixiv-login 库的
 * `PixivOAuthConfig.PIXIV_ANDROID`，不要硬编码。
 */
class PixivOAuth(oauthClient: PixivOAuthClient) : OAuthExchange<PixivAuthResult>(oauthClient) {
    override fun result(value: PixivAuthResult) = value

    fun startLoginUrl(): String = oauthClient.startLogin()

    fun startProvisionalAccountUrl(): String = oauthClient.startProvisionalAccount()

    fun isOAuthCallback(uri: Uri): Boolean = oauthClient.isOAuthCallback(uri)

    /** 库只给 rawBody，需反序列化成本库 [AccountResponse] 才能交给 SessionManager。 */
    suspend fun handleCallback(uri: Uri): PixivAuthResult = withContext(Dispatchers.IO) {
        parseLogin(oauthClient.handleCallback(uri))
    }
}
