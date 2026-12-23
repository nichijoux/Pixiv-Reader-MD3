package com.pixiv.reader.desktop.network

import com.pixiv.api.network.PixivNetwork
import com.pixiv.reader.core.network.search.SauceNaoApiException
import com.pixiv.reader.core.network.search.SauceNaoParser
import com.pixiv.reader.shared.SearchImage
import com.pixiv.reader.shared.SourceResults
import com.pixiv.reader.shared.SourceSearchException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** 独立客户端仅复用代理，不继承 Pixiv 的 Cookie、鉴权、镜像或来源头。 */
internal class SourceSearch(private val http: OkHttpClient) : AutoCloseable {
    constructor(network: PixivNetwork) : this(network.configure(OkHttpClient.Builder())
        .callTimeout(45, TimeUnit.SECONDS)
        .followRedirects(false)
        .retryOnConnectionFailure(false)
        .build())

    private fun thumbnailAddress(value: String): HttpUrl? = value.toHttpUrlOrNull()?.takeIf {
        it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty() &&
            (it.host == "saucenao.com" || it.host.endsWith(".saucenao.com"))
    }

    suspend fun thumbnail(url: String): ByteArray = suspendCancellableCoroutine { task ->
        val request = Request.Builder().url(requireNotNull(thumbnailAddress(url))).build()
        val call = http.newCall(request)
        task.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = task.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) {
                try {
                    val bytes = response.use {
                        require(it.isSuccessful && it.body.contentType()?.type == "image")
                        val max = 2 shl 20
                        it.body.byteStream().readNBytes(max + 1).also { data -> require(data.size in 1..max) }
                    }
                    task.resume(bytes)
                } catch (e: Exception) {
                    task.resumeWithException(e)
                }
            }
        })
    }

    suspend fun find(image: SearchImage, key: String): SourceResults = suspendCancellableCoroutine { task ->
        require(key.length <= 512 && key.none { it.isISOControl() })
        require(image.jpeg.size in 1..(3 shl 20))
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("output_type", "2")
            .addFormDataPart("db", "999")
            .addFormDataPart("numres", "12")
            .addFormDataPart("file", "image.jpg", image.jpeg.toRequestBody("image/jpeg".toMediaType()))
        if (key.isNotBlank()) body.addFormDataPart("api_key", key.trim())
        val request = Request.Builder().url("https://saucenao.com/search.php")
            .header("User-Agent", "PixivReader-Desktop/1.0").post(body.build()).build()
        val call = http.newCall(request)
        task.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = task.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) {
                try {
                    val text = response.use {
                        if (!it.isSuccessful) throw SourceSearchException(it.code)
                        val max = 2 shl 20
                        val payload = it.body.byteStream().readNBytes(max + 1)
                        require(payload.size <= max)
                        payload.decodeToString()
                    }
                    val result = SauceNaoParser.parse(text)
                    val matches = result.matches.take(12).filter { it.similarity.isFinite() }.map { raw ->
                        val url = raw.externalUrls.firstOrNull { value ->
                            val uri = value.toHttpUrlOrNull()
                            uri != null && uri.isHttps && uri.port == 443 && uri.username.isBlank() && uri.password.isBlank()
                        }
                        raw.copy(
                            similarity = raw.similarity.coerceIn(0.0, 100.0),
                            thumbnailUrl = raw.thumbnailUrl?.let(::thumbnailAddress)?.toString(),
                            externalUrls = listOfNotNull(url),
                        )
                    }
                    task.resume(SourceResults(matches, result.longRemaining))
                } catch (e: SauceNaoApiException) {
                    task.resumeWithException(SourceSearchException(e.status))
                } catch (e: Exception) {
                    task.resumeWithException(e)
                }
            }
        })
    }

    override fun close() {
        http.dispatcher.cancelAll()
        http.connectionPool.evictAll()
    }
}
