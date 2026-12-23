package com.pixiv.api.auth

import ceui.pixiv.login.PixivOAuthClient
import ceui.pixiv.login.PixivOAuthConfig
import ceui.pixiv.login.PixivOAuthResult
import ceui.pixiv.login.VerifierStore
import com.google.gson.Gson
import com.google.gson.JsonParseException
import java.io.InterruptedIOException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import com.pixiv.api.model.AccountResponse
import com.pixiv.api.network.PixivClient
import com.pixiv.api.network.PixivNetwork
import okhttp3.OkHttpClient
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.net.URI
import java.net.URLDecoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** 不传递响应正文、回调、底层异常消息或凭据信息。 */
class DesktopOAuthFailure(val problem: Problem, val httpStatus: Int? = null) : Exception(problem.name) {
    enum class Problem { INVALID_CALLBACK, NO_VERIFIER, REJECTED, DNS, TLS, TIMEOUT, NETWORK, RESPONSE }
}

/** Android 库的 PkceUtil 使用 android.util.Base64。这里只替换编码和 URI 处理，授权请求仍由原库发出。 */
class DesktopOAuth(private val client: PixivOAuthClient) {
    class Attempt(val url: String, val verifier: String)

    fun start(create: Boolean): Attempt {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val verifier = encoder.encodeToString(ByteArray(48).also(random::nextBytes))
        val challenge = encoder.encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray()))
        val config = PixivOAuthConfig.PIXIV_ANDROID
        val base = if (create) config.provisionalAccountUrl else config.loginUrl
        val url = base.toHttpUrl().newBuilder()
            .addQueryParameter("code_challenge", challenge)
            .addQueryParameter("code_challenge_method", "S256")
            .addQueryParameter("client", config.clientParam)
            .build()
        require(url.isHttps)
        return Attempt(url.toString(), verifier)
    }

    suspend fun complete(code: String, verifier: String) = account(client.exchangeCodeSuspend(code, verifier))

    suspend fun refresh(token: String) = account(client.refreshTokenSuspend(token.trim()))

    private fun account(result: PixivOAuthResult): AccountResponse {
        when (result) {
            is PixivOAuthResult.Failure.MissingCode ->
                throw DesktopOAuthFailure(DesktopOAuthFailure.Problem.INVALID_CALLBACK)
            is PixivOAuthResult.Failure.MissingVerifier ->
                throw DesktopOAuthFailure(DesktopOAuthFailure.Problem.NO_VERIFIER)
            is PixivOAuthResult.Failure.ServerRejected ->
                throw DesktopOAuthFailure(
                    if (result.httpCode in 200..299) DesktopOAuthFailure.Problem.RESPONSE
                    else DesktopOAuthFailure.Problem.REJECTED, result.httpCode.takeIf { it in 100..599 },
                )
            is PixivOAuthResult.Failure.NetworkError -> {
                val chain = generateSequence(result.cause) { it.cause }.take(10).toList()
                val problem = when {
                    chain.any { it is UnknownHostException } -> DesktopOAuthFailure.Problem.DNS
                    chain.any { it is SSLException } -> DesktopOAuthFailure.Problem.TLS
                    chain.any { it is InterruptedIOException } -> DesktopOAuthFailure.Problem.TIMEOUT
                    else -> DesktopOAuthFailure.Problem.NETWORK
                }
                throw DesktopOAuthFailure(problem)
            }
            is PixivOAuthResult.Success -> Unit
        }
        val account = try {
            gson.fromJson(result.rawBody, AccountResponse::class.java)
        } catch (_: JsonParseException) {
            null
        }
        if (account == null || account.access_token.isNullOrBlank() || account.refresh_token.isNullOrBlank() ||
            (account.user?.id ?: 0L) <= 0L) throw DesktopOAuthFailure(DesktopOAuthFailure.Problem.RESPONSE)
        return account
    }

    companion object {
        private val random = SecureRandom()
        private val gson = Gson()

        fun buildClients(session: SessionManager, network: PixivNetwork, onInvalidRefreshToken: () -> Unit) =
            PixivClient.assemble(session, network, false, onInvalidRefreshToken) { createClient(it) }

        // 登录库只对未设置的头读取 android.os.Build。预先设置系统信息，其余头仍由登录库处理。
        internal fun createClient(
            builder: OkHttpClient.Builder,
            config: PixivOAuthConfig = PixivOAuthConfig.PIXIV_ANDROID,
        ): PixivOAuthClient {
            val os = when {
                System.getProperty("os.name").startsWith("Windows") -> "Windows"
                System.getProperty("os.name").startsWith("Linux") -> "Linux"
                else -> "Desktop"
            }
            val version = System.getProperty("os.version", "").takeWhile { it in '0'..'9' || it == '.' }
                .take(32).ifBlank { "unknown" }
            val client = builder.addInterceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", "PixivReader/1.0 ($os $version)")
                    .header("App-OS", os)
                    .header("App-OS-Version", version)
                    .build()
                chain.proceed(request)
            }.build()
            return PixivOAuthClient(config = config, baseClient = client,
                logHttp = false, verifierStore = verifierStore)
        }

        // 验证串由桌面宿主限时保存，避免 Android 回调入口意外启动。
        val verifierStore = object : VerifierStore {
            override fun save(verifier: String) = error("Use DesktopOAuth.start")
            override fun load(): String? = null
            override fun clear() = Unit
        }

        fun callbackCode(value: String): String? {
            if (value.length !in 1..8192) return null
            return runCatching {
                val uri = URI(value)
                if (uri.scheme != "pixiv" || uri.rawAuthority != "account" || uri.rawPath != "/login" ||
                    uri.rawFragment != null) return null
                val params = uri.rawQuery?.split('&') ?: return null
                val field = params.singleOrNull {
                    URLDecoder.decode(it.substringBefore('='), Charsets.UTF_8) == "code"
                } ?: return null
                URLDecoder.decode(field.substringAfter('=', ""), Charsets.UTF_8)
                    .takeIf { it.isNotBlank() && it.none { ch -> ch.isISOControl() || ch.isWhitespace() } }
            }.getOrNull()
        }
    }
}
