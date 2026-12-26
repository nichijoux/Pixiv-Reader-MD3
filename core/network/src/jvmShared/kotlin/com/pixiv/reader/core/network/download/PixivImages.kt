package com.pixiv.reader.core.network.download

import java.io.OutputStream
import com.pixiv.reader.core.download.HttpDownloadException
import com.pixiv.reader.core.download.parseRetryAfterHeaderMs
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
import java.io.EOFException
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

private class InvalidRange : IOException("Invalid range")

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
                            is TransferPlan.Reject -> throw HttpDownloadException(
                                it.code, parseRetryAfterHeaderMs(it.header("Retry-After")),
                                message = "Image HTTP ${it.code}: ${plan.cause}",
                            )
                            is TransferPlan.Body -> if (!plan.finalSegment) throw InvalidRange()
                        }
                        it.readTransfer(plan, chunkSize = 64 * 1024, active = {
                            if (!current() || call.isCanceled()) throw IOException("Cancelled")
                        }) { bytes, count -> write(bytes, count, plan.total, plan.partial) }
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

// Android 可保留非尾段前缀，桌面在打开文件前重发完整请求。读取期间和最后一块写入前都要复核连接。
inline fun Response.readTransfer(
    plan: TransferPlan.Body,
    chunkSize: Int,
    active: () -> Unit,
    write: (ByteArray, Int) -> Unit,
) {
    val source = body.byteStream()
    val buffer = ByteArray(chunkSize)
    var received = 0L
    while (true) {
        active()
        val count = source.read(buffer)
        active()
        if (count < 0) break
        if (!plan.fits(received, count.toLong())) throw EOFException("Excess download bytes")
        if (received + count == plan.expected) {
            if (source.read() != -1) throw EOFException("Excess download bytes")
            active()
        }
        write(buffer, count)
        received += count
    }
    if (!plan.complete(received)) throw EOFException("Incomplete download: ${plan.start + received} / ${plan.total}")
}
