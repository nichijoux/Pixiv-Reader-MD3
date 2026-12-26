package com.pixiv.reader.desktop.network

import com.pixiv.reader.core.network.SiteCalls
import com.pixiv.api.PixivConstants
import com.pixiv.api.network.ComicApi
import com.pixiv.api.network.FanboxApi
import com.pixiv.reader.core.network.comic.ComicCatalog
import com.pixiv.reader.core.network.fanbox.*
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException

/** 站点客户端不共享 App API 的 Bearer 和 Cookie。受限正文交给官方浏览器处理。 */
internal class DesktopSites(
    private val connection: DesktopConnection,
    internal val cookie: String = "",
) : SiteCalls, AutoCloseable {
    private val lifetime = RequestLifetime()

    override suspend fun <T> request(block: suspend () -> T) =
        connection.request { lifetime.request(block) }

    override fun close() = lifetime.close()

    private fun service(host: String, origin: String): Retrofit {
        val client = connection.network.configure(OkHttpClient.Builder())
            .followRedirects(false)
            .addInterceptor { chain ->
                val request = chain.request()
                if (!connection.isCurrent() || !request.url.isHttps || request.url.host != host ||
                    request.url.port != 443 || request.url.username.isNotEmpty() || request.url.password.isNotEmpty()
                ) throw IOException("Site unavailable")
                val headers = request.newBuilder()
                    .removeHeader("Cookie")
                    .removeHeader("Authorization")
                    .header("User-Agent", PixivConstants.WEB_USER_AGENT)
                    .header("Origin", origin)
                    .header("Referer", "$origin/")
                    .header("Accept", "application/json")
                if (host == "api.fanbox.cc") {
                    if (connection.fanbox !== this) throw IOException("Cookie changed")
                    if (cookie.isNotEmpty()) headers.header("Cookie", cookie)
                } else {
                    headers.header("X-Requested-With", "pixivcomic")
                }
                chain.proceed(headers.build())
            }.build()
        return Retrofit.Builder().baseUrl("https://$host/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build()
    }

    val comic by lazy {
        ComicCatalog(service("comic.pixiv.net", "https://comic.pixiv.net").create(ComicApi::class.java), this)
    }
    val fanbox by lazy {
        val api = service(FANBOX_API_HOST, "https://www.fanbox.cc").create(FanboxApi::class.java)
        FanboxCatalog(api, { fanboxSession(cookie) != null }, this)
    }
}
