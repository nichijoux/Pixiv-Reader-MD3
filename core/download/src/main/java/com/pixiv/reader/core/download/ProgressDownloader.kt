package com.pixiv.reader.core.download

import com.pixiv.reader.core.network.download.executeCancellable

import android.content.Context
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
) {
    @Inject
    constructor(
        @ApplicationContext context: Context,
        pixivRepository: PixivRepository,
    ) : this(File(context.filesDir, "Downloads"), pixivRepository.imageCalls)

    suspend fun download(
        url: String,
        name: String,
        onProgress: suspend (done: Long, total: Long) -> Unit = { _, _ -> },
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val file = File(downloadDir, name).apply { parentFile?.mkdirs() }
            val existing = if (file.exists()) file.length() else 0L
            var needsFullRetry = false
            val request = Request.Builder().url(url).apply {
                if (existing > 0L) header("Range", "bytes=$existing-")
            }.build()
            calls.newCall(request).executeCancellable { resp ->
                when (resp.code) {
                    HTTP_PARTIAL -> {
                        val range = parsePartialContentRange(resp.header("Content-Range"))
                        if (range == null || range.start != existing || range.total == null) {
                            // 无法确认完整范围时回退全量下载，不把分段结束误认为文件结束。
                            file.delete()
                            needsFullRetry = true
                        } else {
                            writeBody(
                                resp, file, append = true, startOffset = existing, total = range.total,
                                expectedBytes = range.end - range.start + 1L, onProgress = onProgress,
                            )
                        }
                    }
                    HTTP_OK -> {
                        writeBody(resp, file, append = false, startOffset = 0L, total = resp.body.contentLength(), onProgress = onProgress)
                    }
                    HTTP_RANGE_NOT_SATISFIABLE -> {
                        val expectedTotal = parseUnsatisfiedTotalLength(resp.header("Content-Range"))
                        if (expectedTotal == null || existing != expectedTotal) {
                            file.delete()
                            needsFullRetry = true
                        }
                    }
                    else -> throw HttpDownloadException(
                        code = resp.code,
                        retryAfterMs = parseRetryAfterHeaderMs(resp.header("Retry-After")),
                        source = RateLimitSource.IMAGE_CDN,
                    )
                }
            }
            if (needsFullRetry) {
                currentCoroutineContext().ensureActive()
                val freshReq = Request.Builder().url(url).build()
                calls.newCall(freshReq).executeCancellable { resp ->
                    if (resp.code != HTTP_OK) {
                        throw HttpDownloadException(
                            code = resp.code,
                            retryAfterMs = parseRetryAfterHeaderMs(resp.header("Retry-After")),
                            source = RateLimitSource.IMAGE_CDN,
                        )
                    }
                    writeBody(resp, file, append = false, startOffset = 0L, total = resp.body.contentLength(), onProgress = onProgress)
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

    private suspend fun writeBody(
        resp: Response,
        file: File,
        append: Boolean,
        startOffset: Long,
        total: Long,
        expectedBytes: Long = if (total >= 0L) total - startOffset else -1L,
        onProgress: suspend (done: Long, total: Long) -> Unit,
    ) {
        val body = resp.body
        body.source().use { source ->
            FileOutputStream(file, append).use { output ->
                val buffer = okio.Buffer()
                var done = startOffset
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = source.read(buffer, CHUNK_SIZE)
                    if (read == -1L) break
                    output.write(buffer.readByteArray())
                    done += read
                    onProgress(done, total)
                }
                if ((expectedBytes >= 0L && done - startOffset != expectedBytes) ||
                    (total >= 0L && done != total)
                ) {
                    throw EOFException("Incomplete download: $done / $total bytes")
                }
            }
        }
    }

    private companion object {
        const val CHUNK_SIZE = 8192L
        const val HTTP_PARTIAL = 206
        const val HTTP_OK = 200
        const val HTTP_RANGE_NOT_SATISFIABLE = 416
    }
}
