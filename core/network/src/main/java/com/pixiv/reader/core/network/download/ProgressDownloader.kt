package com.pixiv.reader.core.network.download

import android.content.Context
import com.pixiv.reader.core.network.R
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.Request
import okhttp3.Response

/**
 * 分块下载到 `filesDir/Downloads`（走 `imageClient` 自动带 Referer）；已有本地文件时发 Range 续传：
 * 206 校验 Content-Range 起点后再追加、200 全量重写、416 仅在总长精确匹配时复用否则删坏片重下；
 * 阻塞网络调用绑定协程取消，取消时中断底层 Call 并保留 `.part`。
 */
@Singleton
class ProgressDownloader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pixivRepository: PixivRepository,
) {

    suspend fun download(
        url: String,
        name: String,
        onProgress: suspend (done: Long, total: Long) -> Unit = { _, _ -> },
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val file = File(context.filesDir, "Downloads/$name").apply { parentFile?.mkdirs() }
            val existing = if (file.exists()) file.length() else 0L
            var needsFullRetry = false
            val request = Request.Builder().url(url).apply {
                if (existing > 0L) header("Range", "bytes=$existing-")
            }.build()
            executeCancellable(request) { resp ->
                when (resp.code) {
                    HTTP_PARTIAL -> {
                        val range = parsePartialContentRange(resp.header("Content-Range"))
                        if (range == null || range.start != existing) {
                            // 续传起点错位：丢弃坏 .part 并回退全量 200 下载
                            file.delete()
                            needsFullRetry = true
                        } else {
                            val expectedTotal = range.total
                                ?: resp.body.contentLength().takeIf { it > 0L }?.let { existing + it }
                                ?: -1L
                            writeBody(resp, file, append = true, startOffset = existing, total = expectedTotal, onProgress = onProgress)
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
                executeCancellable(freshReq) { resp ->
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

    private suspend fun executeCancellable(
        request: Request,
        block: suspend (Response) -> Unit,
    ) {
        val call = pixivRepository.imageClient.newCall(request)
        val handle = currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause != null) call.cancel()
        }
        try {
            call.execute().use { resp -> block(resp) }
        } finally {
            handle.dispose()
        }
    }

    private suspend fun writeBody(
        resp: Response,
        file: File,
        append: Boolean,
        startOffset: Long,
        total: Long,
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
