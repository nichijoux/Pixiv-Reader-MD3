package com.pixiv.reader.core.network.download

import java.io.OutputStream
import com.pixiv.reader.shared.MediaSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException

// 预览既能直写私有临时文件，也能交给内存解码。未声明长度的响应同样逐块限流。
suspend fun MediaSource.receiveImage(
    url: String,
    maxBytes: Int,
    output: OutputStream,
    active: () -> Unit = {},
    progress: ((Float) -> Unit)? = null,
): Long {
    require(maxBytes > 0)
    val context = currentCoroutineContext()
    var received = 0L
    var lastPercent = -1
    stream(url, 0) { bytes, length, total, _ ->
        context.ensureActive()
        active()
        if (total > maxBytes || length > maxBytes - received) throw IOException("Image too large")
        output.write(bytes, 0, length)
        received += length
        if (progress != null && total > 0) {
            val percent = (received * 100 / total).toInt()
            if (percent != lastPercent) {
                lastPercent = percent
                progress(received.toFloat() / total)
            }
        }
    }
    return received
}

internal class PixivImages(
    private val imageCalls: Call.Factory,
    private val current: () -> Boolean,
) : MediaSource {
    override suspend fun read(url: String, maxBytes: Int): ByteArray {
        val output = ByteArrayOutputStream()
        receiveImage(url, maxBytes, output)
        return output.toByteArray()
    }

    override suspend fun stream(
        url: String,
        offset: Long,
        write: (ByteArray, Int, Long, Boolean) -> Unit,
    ) {
        val address = url.toHttpUrl()
        require(offset >= 0 && address.isHttps && address.port == 443 &&
            address.username.isEmpty() && address.password.isEmpty() &&
            (address.host.endsWith(".pximg.net") || address.host.endsWith(".fanbox.cc") ||
                address.host.endsWith(".pixiv.net") || address.host.endsWith(".pixivision.net")))
        fun active() {
            if (!current()) throw IOException("Connection changed")
        }
        imageCalls.receiveImageBytes(address, offset, active = ::active) { call, range ->
            call.readResponse { response ->
                range.read(response, chunkSize = 64 * 1024, active = {
                    active()
                    if (call.isCanceled()) throw IOException("Cancelled")
                }, write = write)
            }
        }
    }
}

// 预览与桌面流使用 OkHttp 的并发调度。取消后等回调离开 write，才允许关闭文件或复用断点。
private suspend fun Call.readResponse(read: (Response) -> Boolean): Boolean {
    val call = this
    val result = CompletableDeferred<Boolean>()
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            result.completeExceptionally(e)
        }

        override fun onResponse(call: Call, response: Response) {
            try {
                result.complete(response.use(read))
            } catch (e: Throwable) {
                result.completeExceptionally(e)
                if (e is Error) throw e
            }
        }
    })
    try {
        return result.await()
    } finally {
        if (!result.isCompleted) {
            call.cancel()
            withContext(NonCancellable) { result.join() }
        }
    }
}
