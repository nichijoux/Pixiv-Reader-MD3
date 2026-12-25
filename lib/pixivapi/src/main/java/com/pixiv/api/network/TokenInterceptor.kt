package com.pixiv.api.network

import com.pixiv.api.auth.AuthRefresher
import com.pixiv.api.auth.SessionManager
import com.pixiv.api.auth.SessionSnapshot
import okhttp3.Interceptor
import okhttp3.Response
import java.io.IOException

class TokenInterceptor(
    private val session: SessionManager,
    private val refresher: AuthRefresher,
    private val onInvalidRefreshToken: () -> Unit = {},
) : Interceptor {

    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        val snapshot = request.tag(SessionSnapshot::class.java) ?: session.snapshot()
        var response = chain.proceed(request)

        if (isTokenExpired(response, snapshot)) {
            // 写请求可能已送达。只为下一次操作更新令牌，让原调用方拿到失败。
            if (request.method != "GET" && request.method != "HEAD") {
                try {
                    refresher.refreshAndGetBearerBlocking(request.header("authorization"), snapshot)
                } catch (error: IOException) {
                    response.close()
                    throw error
                }
                return response
            }
            response.close()
            val newBearer = refresher.refreshAndGetBearerBlocking(
                tokenForThisRequest = request.header("authorization"),
                expectedSession = snapshot,
            ) ?: throw IOException("access token expired and refresh failed")
            if (session.snapshot().generation != snapshot.generation) throw IOException("Session changed")
            response = chain.proceed(
                request.newBuilder()
                    .header("authorization", newBearer)
                    .build()
            )
        }
        return response
    }

    private fun isTokenExpired(response: Response, snapshot: SessionSnapshot): Boolean {
        if (response.code != 400) return false
        // peekBody 不消费原响应流，可以安全 close 后重放
        val body = runCatching { response.peekBody(1024 * 1024).string() }.getOrNull() ?: return false
        if (body.contains(TOKEN_ERROR_OAUTH)) return true
        if (body.contains(TOKEN_ERROR_INVALID_REFRESH) && session.logoutIfCurrent(snapshot)) {
            onInvalidRefreshToken()
        }
        return false
    }

    companion object {
        private const val TOKEN_ERROR_OAUTH = "Error occurred at the OAuth process"
        private const val TOKEN_ERROR_INVALID_REFRESH = "Invalid refresh token"
    }
}

/**
 * 图片 CDN 拦截器：pximg.net 各子域必须带 Referer 否则 403。
 * COMIC 的封面/正文图只认 `comic.pixiv.net`，需按域名分流；正文打乱图另需按页签名头，
 * 由 core:network 的 ComicPageLoader 自行下载，不经过本拦截器。
 */
class ImageInterceptor(private val imageHost: String = "") : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val original = chain.request()
        if (original.url.host.endsWith(".pximg.net")) {
            val referer = when (original.url.host) {
                "img-comic.pximg.net", "public-img-comic.pximg.net" -> "https://comic.pixiv.net/"
                else -> "https://app-api.pixiv.net/"
            }
            val builder = original.newBuilder()
                .header("Referer", referer)
                .header("User-Agent", com.pixiv.api.PixivConstants.APP_USER_AGENT)
            if (imageHost.isNotEmpty() && original.url.host == "i.pximg.net") {
                builder.url(original.url.newBuilder().host(imageHost).build())
                    .removeHeader("Host")
                    .removeHeader("Authorization")
                    .removeHeader("Cookie")
            }
            return chain.proceed(builder.build())
        }
        return chain.proceed(original)
    }
}
