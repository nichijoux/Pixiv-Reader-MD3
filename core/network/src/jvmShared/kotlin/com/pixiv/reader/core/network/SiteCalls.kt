package com.pixiv.reader.core.network

import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import com.pixiv.api.PixivConstants
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.network.fanbox.FANBOX_API_HOST
import java.io.IOException
import okhttp3.Request
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** 站点共享请求解析，连接和凭据的生命周期由客户端控制。 */
interface SiteCalls {
    suspend fun <T> request(block: suspend () -> T): T

    object Direct : SiteCalls {
        override suspend fun <T> request(block: suspend () -> T): T {
            currentCoroutineContext().ensureActive()
            val result = block()
            currentCoroutineContext().ensureActive()
            return result
        }
    }
}

// 持有同一连接的接口与请求作用域，禁止在检查代次之后再取一次可变客户端。
class AppRequests(
    private val api: AppApi,
    private val calls: SiteCalls = SiteCalls.Direct,
    internal val uid: Long = 0L,
) {
    suspend operator fun <T> invoke(block: suspend AppApi.() -> T): T = calls.request { api.block() }
}

internal const val COMIC_ORIGIN = "https://comic.pixiv.net"
internal const val FANBOX_ORIGIN = "https://www.fanbox.cc"

internal enum class SiteEndpoint(val host: String, private val origin: String) {
    COMIC("comic.pixiv.net", COMIC_ORIGIN),
    FANBOX(FANBOX_API_HOST, FANBOX_ORIGIN);

    fun <T> service(client: OkHttpClient, api: Class<T>): T =
        Retrofit.Builder().baseUrl("https://$host/")
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(api)

    // 先清理从其他客户端继承的凭据，确认地址后才允许读取站点 Cookie。
    fun prepare(request: Request, allowCdn: Boolean = false, cookie: () -> String?): Request {
        val headers = request.newBuilder().removeHeader("Cookie").removeHeader("Authorization")
        val url = request.url
        if (!url.isHttps || url.port != 443 || url.host != host ||
            url.username.isNotEmpty() || url.password.isNotEmpty()
        ) {
            if (this == COMIC && allowCdn) return headers.build()
            throw IOException("Site unavailable")
        }
        headers.header("Origin", origin)
            .header("Referer", "$origin/")
            .header("Accept", "application/json")
            .header("User-Agent", PixivConstants.WEB_USER_AGENT)
        if (this == COMIC) headers.header("X-Requested-With", "pixivcomic")
        cookie()?.takeIf { it.isNotEmpty() }?.let { headers.header("Cookie", it) }
        return headers.build()
    }
}
