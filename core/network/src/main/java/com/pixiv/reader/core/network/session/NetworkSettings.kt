package com.pixiv.reader.core.network.session

import androidx.annotation.Keep
import com.pixiv.api.PixivConstants
import com.pixiv.api.network.ImageInterceptor
import com.pixiv.api.network.PixivNetwork
import java.io.IOException
import java.net.Proxy
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request

@Keep
data class NetworkSettings(
    val imageHost: String = "",
    val dnsMode: String = "system",
    val dohUrl: String = "",
    val staticHosts: String = "",
    val omitSni: Boolean = false,
    val proxyMode: String = "system",
    val proxyHost: String = "",
    val proxyPort: String = "",
) {
    companion object {
        // PixEz lib/er/hoster.dart 的兼容模式地址，独立于用户保存的静态解析表。
        const val PRESET_HOSTS = "app-api.pixiv.net 210.140.139.155\n" +
            "oauth.secure.pixiv.net 210.140.139.155\n" +
            "i.pximg.net 210.140.139.133\n" +
            "s.pximg.net 210.140.139.133"
    }

    fun build(): PixivNetwork {
        val proxy = when (proxyMode) {
            "system" -> null
            "direct" -> Proxy.NO_PROXY
            "http" -> PixivNetwork.proxy(Proxy.Type.HTTP, proxyHost.trim(), proxyPort.toInt())
            "socks" -> PixivNetwork.proxy(Proxy.Type.SOCKS, proxyHost.trim(), proxyPort.toInt())
            else -> error("proxyMode")
        }
        // 隧道代理由代理端解析目标域名，避免误导用户或额外泄露解析请求。
        val dns = when {
            proxy != null && proxy != Proxy.NO_PROXY -> Dns.SYSTEM
            dnsMode == "system" -> Dns.SYSTEM
            dnsMode == "preset" -> PixivNetwork.staticDns(PRESET_HOSTS)
            dnsMode == "doh" -> PixivNetwork.doh(dohUrl.trim(), proxy)
            dnsMode == "static" -> PixivNetwork.staticDns(staticHosts)
            else -> error("dnsMode")
        }
        return PixivNetwork(imageHost.trim(), dns, proxy, omitSni)
    }

    suspend fun probe(): List<Int?> = withContext(Dispatchers.IO) {
        val config = build()
        val client = config.configure(OkHttpClient.Builder())
            .addInterceptor(ImageInterceptor(config.imageHost))
            .followRedirects(false)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
        listOf(PixivConstants.APP_API_HOST, PixivConstants.OAUTH_HOST, PixivConstants.IMAGE_CDN_HOST).map { url ->
            async {
                val request = Request.Builder().url(url).head().build()
                try {
                    client.newCall(request).execute().use { it.code }
                } catch (_: IOException) {
                    null
                }
            }
        }.awaitAll()
    }
}
