package com.pixiv.reader.core.network.session

import androidx.annotation.Keep
import com.pixiv.api.PixivConstants
import com.pixiv.api.network.ImageInterceptor
import com.pixiv.api.network.PixivNetwork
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

enum class NetworkProbeTarget {
    API,
    OAUTH,
    IMAGE,
}

enum class NetworkProbeError {
    TIMEOUT,
    CONNECTION_RESET,
    CONNECTION_REFUSED,
    DNS_FAILED,
    TLS_FAILED,
    NETWORK_ERROR,
}

data class NetworkProbeResult(
    val target: NetworkProbeTarget,
    val statusCode: Int? = null,
    val latencyMs: Long = 0L,
    val error: NetworkProbeError? = null,
) {
    val isReachable: Boolean get() = statusCode != null
    val isRejectedByServer: Boolean get() = statusCode == 403
}

@Keep
data class NetworkSettings(
    val imageHost: String = "",
    val proxyMode: String = "system",
    val proxyHost: String = "",
    val proxyPort: String = "",
) {
    val usesExplicitProxy: Boolean get() = proxyMode == "http" || proxyMode == "socks"

    fun build(): PixivNetwork {
        val proxy = when (proxyMode) {
            "system" -> null
            "http" -> PixivNetwork.proxy(Proxy.Type.HTTP, proxyHost.trim(), proxyPort.toInt())
            "socks" -> PixivNetwork.proxy(Proxy.Type.SOCKS, proxyHost.trim(), proxyPort.toInt())
            else -> error("proxyMode")
        }
        return PixivNetwork(imageHost = imageHost.trim(), proxy = proxy)
    }

    suspend fun probeTargets(): List<NetworkProbeResult> = withContext(Dispatchers.IO) {
        val config = build()
        val client = config.configure(OkHttpClient.Builder())
            .addInterceptor(ImageInterceptor(config.imageHost))
            .followRedirects(false)
            .callTimeout(10, TimeUnit.SECONDS)
            .build()
        val targets = listOf(
            NetworkProbeTarget.API to PixivConstants.APP_API_HOST,
            NetworkProbeTarget.OAUTH to PixivConstants.OAUTH_HOST,
            NetworkProbeTarget.IMAGE to PixivConstants.IMAGE_CDN_HOST,
        )
        targets.map { (target, url) ->
            async {
                val request = Request.Builder().url(url).head().build()
                val startNs = System.nanoTime()
                try {
                    val code = client.newCall(request).execute().use { it.code }
                    val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
                    NetworkProbeResult(target = target, statusCode = code, latencyMs = elapsedMs)
                } catch (e: IOException) {
                    val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNs)
                    NetworkProbeResult(
                        target = target,
                        latencyMs = elapsedMs,
                        error = classifyProbeFailure(e),
                    )
                }
            }
        }.awaitAll()
    }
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
