package com.pixiv.reader.core.network.session

import androidx.annotation.Keep
import com.google.gson.JsonParser
import com.pixiv.api.PixivConstants
import com.pixiv.api.network.ImageInterceptor
import com.pixiv.api.network.PixivNetwork
import com.pixiv.reader.core.network.download.executeCancellable
import okhttp3.Call
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.Proxy
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

@Keep
data class NetworkSettings(
    val imageHost: String = "",
    val proxyMode: String = "system",
    val proxyHost: String = "",
    val proxyPort: String = "",
) {
    constructor(form: NetworkForm) : this(form.imageHost, form.proxyMode, form.proxyHost, form.proxyPort)

    fun form() = NetworkForm(imageHost, when (proxyMode) {
        "direct", "experimental" -> "system"
        else -> proxyMode
    }, proxyHost, proxyPort)

    fun normalized(): NetworkSettings {
        val canonical = form().normalized()
        // Android 旧设置会在回到系统代理后保留上次手填的地址，停用时不参与建连。
        return if (canonical.usesExplicitProxy) NetworkSettings(canonical)
        else copy(imageHost = canonical.imageHost, proxyMode = canonical.proxyMode)
    }

    fun build(): PixivNetwork {
        val value = form().normalized()
        return try {
            val proxy = when (value.proxyMode) {
                "http" -> PixivNetwork.proxy(Proxy.Type.HTTP, value.proxyHost, value.proxyPort.toInt())
                "socks" -> PixivNetwork.proxy(Proxy.Type.SOCKS, value.proxyHost, value.proxyPort.toInt())
                else -> null
            }
            PixivNetwork(imageHost = value.imageHost, proxy = proxy)
        } catch (e: IllegalArgumentException) {
            throw InvalidNetworkForm(e)
        }
    }

    suspend fun probeTargets(
        decodeImage: (ByteArray) -> Boolean,
    ): List<NetworkProbeResult> = withContext(Dispatchers.IO) {
        // 探测结束时清空连接池也会关闭套接字，必须与建连一起留在后台。
        val config = build()
        val client = config.configure(OkHttpClient.Builder())
            .addInterceptor(ImageInterceptor(config.imageHost))
            .followRedirects(false)
            .retryOnConnectionFailure(false)
            .callTimeout(12, TimeUnit.SECONDS)
            .build()
        try {
            probeTargets(client, decodeImage)
        } finally {
            client.connectionPool.evictAll()
        }
    }
}

private const val SAMPLE_IMAGE = PixivConstants.IMAGE_CDN_HOST +
    "c/540x540_70/img-master/img/2019/03/30/16/33/50/73949833_p0_master1200.jpg"
private const val SAMPLE_LIMIT = 1024L * 1024

internal suspend fun probeTargets(
    client: Call.Factory,
    decodeImage: ((ByteArray) -> Boolean)? = null,
): List<NetworkProbeResult> = withContext(Dispatchers.IO) {
    val targets = listOf(
        NetworkProbeTarget.API to PixivConstants.APP_API_HOST + "v1/walkthrough/illusts",
        NetworkProbeTarget.OAUTH to PixivConstants.OAUTH_HOST,
        NetworkProbeTarget.IMAGE to SAMPLE_IMAGE,
    )
    targets.map { (target, url) ->
        async {
            val verify = decodeImage != null && target != NetworkProbeTarget.OAUTH
            val request = Request.Builder().url(url)
                .header("Cache-Control", "no-cache, no-store")
                .header("User-Agent", PixivConstants.APP_USER_AGENT)
                .apply {
                    if (!verify) head()
                    if (target == NetworkProbeTarget.API) {
                        header("app-os", "ios")
                        header("app-os-version", PixivConstants.APP_OS_VERSION)
                        header("app-version", PixivConstants.APP_VERSION)
                    }
                }.build()
            val startNs = System.nanoTime()
            fun result(response: Response? = null, error: NetworkProbeError? = null): NetworkProbeResult {
                val valid = if (verify && response != null) response.validSample(target, checkNotNull(decodeImage)) else null
                return NetworkProbeResult(
                    target = target, statusCode = response?.code, error = error,
                    latencyMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs),
                    protocol = response?.protocol?.toString(),
                    contentValid = valid,
                )
            }
            try {
                client.newCall(request).executeCancellable { result(it) }
            } catch (e: IOException) {
                result(error = classifyProbeFailure(e))
            }
        }
    }.awaitAll()
}

// 限制解压后的字节数，避免把错误页面、半张图或超大响应当作测试成功。
private fun Response.validSample(target: NetworkProbeTarget, decodeImage: (ByteArray) -> Boolean): Boolean {
    if (code != 200) return false
    val bytes = peekBody(SAMPLE_LIMIT + 1).bytes()
    if (bytes.size > SAMPLE_LIMIT || bytes.size < 4) return false
    if (target == NetworkProbeTarget.IMAGE) {
        return bytes[0] == 0xff.toByte() && bytes[1] == 0xd8.toByte() && bytes[2] == 0xff.toByte() &&
            bytes[bytes.lastIndex - 1] == 0xff.toByte() && bytes.last() == 0xd9.toByte() && decodeImage(bytes)
    }
    return runCatching {
        JsonParser.parseString(bytes.decodeToString()).asJsonObject.getAsJsonArray("illusts")
            .any { it.isJsonObject && it.asJsonObject.get("id")?.asLong?.let { id -> id > 0 } == true }
    }.getOrDefault(false)
}

internal fun classifyProbeFailure(error: IOException): NetworkProbeError {
    val chain = generateSequence<Throwable>(error) { it.cause }.toList()
    if (chain.any { it is UnknownHostException }) return NetworkProbeError.DNS_FAILED
    if (chain.any { it is SocketTimeoutException || it is InterruptedIOException }) {
        return NetworkProbeError.TIMEOUT
    }
    if (chain.any { it is ConnectException }) return NetworkProbeError.CONNECTION_REFUSED
    val combinedMessage = chain.mapNotNull { it.message?.lowercase() }.joinToString(" ")
    if (
        combinedMessage.contains("reset") ||
        combinedMessage.contains("broken pipe") ||
        combinedMessage.contains("connection abort") ||
        combinedMessage.contains("unexpected eof") ||
        combinedMessage.contains("closed by peer")
    ) {
        return NetworkProbeError.CONNECTION_RESET
    }
    if (chain.any { it is SSLException }) return NetworkProbeError.TLS_FAILED
    if (chain.any { it is SocketException }) return NetworkProbeError.CONNECTION_RESET
    return NetworkProbeError.NETWORK_ERROR
}
