package com.pixiv.reader.desktop.network

import com.pixiv.reader.shared.MediaSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.IOException

private val rangeHeader = Regex("""bytes (\d+)-(\d+)/(\d+)""")
private class InvalidRange : IOException("Invalid range")

internal class PixivImages(
    private val imageCalls: Call.Factory,
    private val current: () -> Boolean,
) : MediaSource {
    override suspend fun read(url: String, maxBytes: Int): ByteArray {
        require(maxBytes > 0)
        val output = ByteArrayOutputStream()
        stream(url, 0) { bytes, length, total, _ ->
            if (total > maxBytes || length > maxBytes - output.size()) throw IOException("Image too large")
            output.write(bytes, 0, length)
        }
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
        check(current())
        try {
            receive(Request.Builder().url(address), offset, write)
        } catch (e: InvalidRange) {
            if (offset == 0L) throw e
            currentCoroutineContext().ensureActive()
            check(current())
            receive(Request.Builder().url(address), 0, write)
        }
    }

    private suspend fun receive(
        builder: Request.Builder,
        offset: Long,
        write: (ByteArray, Int, Long, Boolean) -> Unit,
    ) {
        val request = builder.apply {
            if (offset > 0) header("Range", "bytes=$offset-")
        }.build()
        val call = imageCalls.newCall(request)
        val result = CompletableDeferred<Unit>()
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                result.completeExceptionally(e)
            }

            override fun onResponse(call: Call, response: Response) {
                try {
                    response.use {
                        if (it.code == 416) throw InvalidRange()
                        if (!it.isSuccessful) throw IOException("Image HTTP ${it.code}")
                        val partial = it.code == 206
                        val length = it.body.contentLength()
                        val total = if (partial) {
                            val range = rangeHeader.matchEntire(it.header("Content-Range").orEmpty())?.groupValues
                                ?: throw InvalidRange()
                            val start = range[1].toLongOrNull() ?: throw InvalidRange()
                            val end = range[2].toLongOrNull() ?: throw InvalidRange()
                            val size = range[3].toLongOrNull() ?: throw InvalidRange()
                            if (start != offset || start > end || end != size - 1 ||
                                length >= 0 && length != size - start) throw InvalidRange()
                            size
                        } else length
                        val buffer = ByteArray(64 * 1024)
                        var received = 0L
                        val source = it.body.byteStream()
                        while (true) {
                            if (!current() || call.isCanceled()) throw IOException("Cancelled")
                            val count = source.read(buffer)
                            // 阻塞读取期间可能已切换连接，旧数据不能追加到续传文件。
                            if (!current() || call.isCanceled()) throw IOException("Cancelled")
                            if (count < 0) break
                            write(buffer, count, total, partial)
                            received += count
                        }
                        if (received == 0L || total >= 0 && received + (if (partial) offset else 0L) != total) {
                            throw IOException("Incomplete image")
                        }
                    }
                    result.complete(Unit)
                } catch (e: Throwable) {
                    result.completeExceptionally(e)
                    if (e is Error) throw e
                }
            }
        })
        try {
            result.await()
        } finally {
            // 取消后必须等回调离开 write，才能关闭文件并允许重试复用断点。
            if (!result.isCompleted) {
                call.cancel()
                withContext(NonCancellable) { result.join() }
            }
        }
    }
}
