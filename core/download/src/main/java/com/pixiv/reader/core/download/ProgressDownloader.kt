package com.pixiv.reader.core.download

import android.content.Context
import com.pixiv.reader.core.network.download.executeCancellable
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Request
import okhttp3.Response

/**
 * 分块下载到 `filesDir/Downloads`（走 `imageClient` 自动带 Referer）；已有本地文件时发 Range 续传：
 * 206 校验续传起点、分段长度与文件总长，200 全量重写，416 仅在总长匹配时复用；
 * 阻塞网络调用绑定协程取消，取消时中断底层 Call 并保留 `.part`。
 */
@Singleton
class ProgressDownloader internal constructor(
    private val downloadDir: File,
    private val calls: Call.Factory,
    private val connection: () -> Any = { calls },
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        pixivRepository: PixivRepository,
    ) : this(File(context.filesDir, "Downloads"), pixivRepository.imageCalls, { pixivRepository.imageClient })

    suspend fun download(
        url: String,
        name: String,
        maxBytes: Long = Long.MAX_VALUE,
        onProgress: suspend (done: Long, total: Long) -> Unit = { _, _ -> },
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val file = File(downloadDir, name).apply { parentFile?.mkdirs() }
            if (file.name.endsWith(".part")) bindDownloadCheckpoint(file)
            require(maxBytes > 0)
            var fullRetry = file.length() > maxBytes
            while (true) {
                ensureDownloadActive()
                val version = connection()
                val existing = if (fullRetry) 0L else file.length()
                val request = Request.Builder().url(url).apply {
                    if (existing > 0L) header("Range", "bytes=$existing-")
                }.build()
                try {
                    val finished = calls.newCall(request).executeCancellable { resp ->
                        ensureDownloadActive()
                        if (version !== connection()) return@executeCancellable false
                        val plan = transferPlan(resp.code, existing, resp.header("Content-Range"), resp.body.contentLength())
                        when {
                            fullRetry && resp.code != 200 -> throw resp.failure()
                            plan is TransferPlan.Reject -> {
                                if (resp.code == 206) throw EOFException("Inconsistent Content-Length")
                                throw resp.failure()
                            }
                            plan == TransferPlan.Restart -> false
                            plan == TransferPlan.Reuse -> file.isFile && file.length() == existing
                            plan is TransferPlan.Body -> {
                                if (plan.total > maxBytes) throw EOFException("Download too large")
                                writeBody(resp, file, plan, version, maxBytes, onProgress)
                                true
                            }
                            else -> error("Unknown transfer plan")
                        }
                    }
                    ensureDownloadActive()
                    if (version !== connection()) continue
                    if (finished) break
                    if (fullRetry) throw EOFException("Invalid full download")
                    fullRetry = true
                } catch (error: Exception) {
                    ensureDownloadActive()
                    if (version === connection() || error is CancellationException) throw error
                }
            }
            Result.success(file)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // 协程取消时 OkHttp 可能抛 IOException("Canceled")，统一转为取消透传
            currentCoroutineContext().ensureActive()
            Result.failure(e)
        }
    }

    private fun Response.failure() = HttpDownloadException(
        code = code,
        retryAfterMs = parseRetryAfterHeaderMs(header("Retry-After")),
        source = RateLimitSource.IMAGE_CDN,
    )

    private suspend fun writeBody(
        resp: Response,
        file: File,
        plan: TransferPlan.Body,
        version: Any,
        maxBytes: Long,
        onProgress: suspend (done: Long, total: Long) -> Unit,
    ) {
        val body = resp.body
        body.source().use { source ->
            if (plan.partial && file.length() != plan.start) throw EOFException("Checkpoint changed")
            FileOutputStream(file, plan.partial).use { output ->
                val buffer = okio.Buffer()
                var received = 0L
                while (true) {
                    ensureDownloadActive()
                    val read = source.read(buffer, CHUNK_SIZE)
                    ensureDownloadActive()
                    if (version !== connection()) throw EOFException("Connection changed")
                    if (read == -1L) break
                    if (!plan.fits(received, read) || read > maxBytes - plan.start - received) {
                        throw EOFException("Excess download bytes")
                    }
                    // 确认最后一块没有越界后才写入，避免下次 416 误认坏断点为完整文件。
                    if (received + read == plan.expected) {
                        if (!source.exhausted()) throw EOFException("Excess download bytes")
                        ensureDownloadActive()
                        if (version !== connection()) throw EOFException("Connection changed")
                    }
                    output.write(buffer.readByteArray())
                    received += read
                    onProgress(plan.start + received, plan.total)
                }
                if (!plan.complete(received) || file.length() != plan.start + received) {
                    throw EOFException("Incomplete download: ${plan.start + received} / ${plan.total} bytes")
                }
            }
        }
    }

    private companion object {
        const val CHUNK_SIZE = 8192L
    }
}
