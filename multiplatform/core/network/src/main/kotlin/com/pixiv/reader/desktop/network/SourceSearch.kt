package com.pixiv.reader.desktop.network

import com.pixiv.api.network.PixivNetwork
import com.pixiv.reader.core.network.search.sauceThumbnail
import com.pixiv.reader.core.network.search.searchSources
import com.pixiv.reader.shared.SearchImage
import com.pixiv.reader.shared.SourceResults
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.*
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

    suspend fun thumbnail(url: String): ByteArray = suspendCancellableCoroutine { task ->
        val request = Request.Builder().url(requireNotNull(sauceThumbnail(url))).build()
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

    suspend fun find(image: SearchImage, key: String): SourceResults {
        require(image.jpeg.size <= (3 shl 20))
        return http.searchSources(image.jpeg, key, "PixivReader-Desktop/1.0")
    }

    override fun close() {
        http.dispatcher.cancelAll()
        http.connectionPool.evictAll()
    }
}
