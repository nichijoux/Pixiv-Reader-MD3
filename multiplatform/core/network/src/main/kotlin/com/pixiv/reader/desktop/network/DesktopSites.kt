package com.pixiv.reader.desktop.network

import com.pixiv.reader.core.network.SiteCalls
import com.pixiv.reader.core.network.session.RequestLifetime
import com.pixiv.reader.core.network.SiteEndpoint
import com.pixiv.api.network.ComicApi
import com.pixiv.api.network.FanboxApi
import com.pixiv.reader.core.network.comic.ComicCatalog
import com.pixiv.reader.core.network.fanbox.*
import okhttp3.OkHttpClient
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

    private fun <T> service(site: SiteEndpoint, api: Class<T>): T {
        val client = connection.network.configure(OkHttpClient.Builder())
            .followRedirects(false)
            .addInterceptor { chain ->
                connection.requireCurrent()
                val request = site.prepare(chain.request()) {
                    if (site == SiteEndpoint.COMIC) return@prepare null
                    if (connection.fanbox !== this) throw IOException("Cookie changed")
                    cookie
                }
                chain.proceed(request)
            }.build()
        return site.service(client, api)
    }

    val comic by lazy {
        ComicCatalog(service(SiteEndpoint.COMIC, ComicApi::class.java), this)
    }
    val fanbox by lazy {
        val api = service(SiteEndpoint.FANBOX, FanboxApi::class.java)
        FanboxCatalog(api, { fanboxSession(cookie) != null }, this)
    }
}
