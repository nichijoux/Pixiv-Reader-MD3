package com.pixiv.reader.core.network.download

import com.pixiv.reader.core.download.TransferPlan
import com.pixiv.reader.core.download.transferPlan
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
                        if (!current() || call.isCanceled()) throw IOException("Cancelled")
                        val plan = transferPlan(it.code, offset, it.header("Content-Range"), it.body.contentLength())
                        when (plan) {
                            TransferPlan.Restart -> throw InvalidRange()
                            TransferPlan.Reuse -> {
                                write(byteArrayOf(), 0, offset, true)
                                return@use
                            }
                            is TransferPlan.Reject -> throw IOException("Image HTTP ${it.code}: ${plan.cause}")
                            is TransferPlan.Body -> if (!plan.finalSegment) throw InvalidRange()
                        }
                        val buffer = ByteArray(64 * 1024)
                        var received = 0L
                        val source = it.body.byteStream()
                        while (true) {
                            if (!current() || call.isCanceled()) throw IOException("Cancelled")
                            val count = source.read(buffer)
                            // 阻塞读取期间可能已切换连接，旧数据不能追加到续传文件。
                            if (!current() || call.isCanceled()) throw IOException("Cancelled")
                            if (count < 0) break
                            if (!plan.fits(received, count.toLong())) throw IOException("Excess image bytes")
                            if (received + count == plan.expected) {
                                if (source.read() != -1) throw IOException("Excess image bytes")
                                if (!current() || call.isCanceled()) throw IOException("Cancelled")
                            }
                            write(buffer, count, plan.total, plan.partial)
                            received += count
                        }
                        if (!plan.complete(received)) {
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
