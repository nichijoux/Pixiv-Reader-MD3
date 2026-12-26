package com.pixiv.reader.core.network.search

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private const val MAX_RESPONSE = 2L shl 20

private fun externalAddress(value: String) = value.toHttpUrlOrNull()?.takeIf {
    it.isHttps && it.port == 443 && it.username.isEmpty() && it.password.isEmpty()
}

fun sauceThumbnail(value: String): HttpUrl? = externalAddress(value)?.takeIf {
    it.host == "saucenao.com" || it.host.endsWith(".saucenao.com")
}

internal suspend fun <T> OkHttpClient.sourceResponse(request: Request, read: (Response) -> T): T =
    suspendCancellableCoroutine { task ->
        val call = newCall(request)
        task.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) = task.resumeWithException(e)
            override fun onResponse(call: Call, response: Response) {
                try {
                    task.resume(response.use { read(it) })
                } catch (e: SauceNaoApiException) {
                    task.resumeWithException(SourceSearchException(e.status))
                } catch (e: Exception) {
                    task.resumeWithException(e)
                }
            }
        })
    }

// 上传只能发送一次，也不能跟随跳转传出原图和查询密钥。
internal fun OkHttpClient.Builder.sourceClient() =
    followRedirects(false).retryOnConnectionFailure(false).build()

// 独立客户端由宿主提供，上传固定匿名文件名。响应正文与服务端报错不得进入界面和日志。
suspend fun OkHttpClient.searchSources(jpeg: ByteArray?, key: String, agent: String): SourceResults {
    currentCoroutineContext().ensureActive()
    if (jpeg == null || jpeg.isEmpty()) throw SourceSearchException(SourceSearchException.EMPTY_IMAGE)
    if (key.length > 512 || key.any { it.isISOControl() }) throw SourceSearchException(403)
    val body = MultipartBody.Builder().setType(MultipartBody.FORM)
        .addFormDataPart("output_type", "2")
        .addFormDataPart("db", "999")
        .addFormDataPart("numres", "12")
        .addFormDataPart("file", "image.jpg", jpeg.toRequestBody("image/jpeg".toMediaType()))
    if (key.isNotBlank()) body.addFormDataPart("api_key", key.trim())
    val request = Request.Builder().url("https://saucenao.com/search.php")
        .header("User-Agent", agent).post(body.build()).build()
    return sourceResponse(request) { response ->
        if (!response.isSuccessful) throw SourceSearchException(response.code)
        val source = response.body.source()
        require(!source.request(MAX_RESPONSE + 1))
        val result = SauceNaoParser.parse(source.readUtf8())
        val matches = result.matches.asSequence().filter { it.similarity.isFinite() }.take(12).map { raw ->
            raw.copy(
                similarity = raw.similarity.coerceIn(0.0, 100.0),
                thumbnailUrl = raw.thumbnailUrl?.let(::sauceThumbnail)?.toString(),
                externalUrls = listOfNotNull(raw.externalUrls.firstOrNull { externalAddress(it) != null }),
            )
        }.toList()
        SourceResults(matches, result.longRemaining)
    }
}
