package com.pixiv.reader.core.network.download

import com.pixiv.reader.core.download.HttpDownloadException
import com.pixiv.reader.core.download.TransferPlan
import com.pixiv.reader.core.download.parseRetryAfterHeaderMs
import com.pixiv.reader.core.download.transferPlan
import java.io.EOFException
import java.io.IOException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import okhttp3.Call
import okhttp3.HttpUrl
import okhttp3.Request
import okhttp3.Response

// 只有在第一轮未写入任何字节时才允许重发。回退请求不带 Range，原断点留到首个有效块。
suspend fun Call.Factory.receiveImageBytes(
    address: HttpUrl,
    offset: Long,
    forceFull: Boolean = false,
    active: () -> Unit,
    receive: suspend (Call, ImageRange) -> Boolean,
) {
    require(offset >= 0)
    var full = forceFull
    while (true) {
        currentCoroutineContext().ensureActive()
        active()
        val start = if (full) 0L else offset
        val request = Request.Builder().url(address).apply {
            if (start > 0) header("Range", "bytes=$start-")
        }.build()
        if (receive(newCall(request), ImageRange(start, full))) return
        if (full) throw IOException("Invalid range")
        full = true
    }
}

class ImageRange internal constructor(val start: Long, val full: Boolean) {
    inline fun read(
        response: Response,
        chunkSize: Int,
        keepPrefix: Boolean = false,
        maxBytes: Long = Long.MAX_VALUE,
        active: () -> Unit,
        write: (ByteArray, Int, Long, Boolean) -> Unit,
    ): Boolean {
        require(chunkSize > 0)
        active()
        val plan = transferPlan(response.code, start, response.header("Content-Range"), response.body.contentLength())
        if (full && response.code != 200) {
            throw HttpDownloadException(response.code, parseRetryAfterHeaderMs(response.header("Retry-After")))
        }
        when (plan) {
            TransferPlan.Restart -> {
                if (start == 0L && !keepPrefix) throw IOException("Invalid range")
                return false
            }
            TransferPlan.Reuse -> write(byteArrayOf(), 0, start, true)
            is TransferPlan.Body -> {
                if (!plan.finalSegment && !keepPrefix) return false
                if (plan.total > maxBytes) throw EOFException("Download too large")
                response.readTransfer(plan, chunkSize, active) { bytes, count ->
                    write(bytes, count, plan.total, plan.partial)
                }
            }
            is TransferPlan.Reject -> {
                if (response.code == 206) throw EOFException("Inconsistent Content-Length")
                throw HttpDownloadException(response.code, parseRetryAfterHeaderMs(response.header("Retry-After")))
            }
        }
        return true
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
