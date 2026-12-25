package com.pixiv.reader.core.network.ugoira

import android.content.Context
import android.util.Log
import com.pixiv.reader.core.common.media.ANIMATION_ARCHIVE_BYTES
import com.pixiv.reader.core.common.media.ANIMATION_FRAME_LIMIT
import com.pixiv.reader.core.download.TransferPlan
import com.pixiv.reader.core.download.transferPlan
import com.pixiv.reader.core.network.download.executeCancellable
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Request

data class UgoiraFrame(val file: File, val delayMs: Int)

/** 仅缓存已完成的帧清单。取消一次载入不会让后续请求复用已取消的任务。 */
@Singleton
class UgoiraLoader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pixivRepository: PixivRepository,
) {

    private val locks = Array(16) { Mutex() }
    private val completed = LinkedHashMap<Pair<Long, Long>, List<UgoiraFrame>>(16, 0.75f, true)

    /**
     * 失败返回 null；成功结果进程内缓存，同 id 重复调用不重新请求。
     * onProgress 在 IO 线程回调（0..1，按整百分比降频），磁盘命中时不回调。
     */
    suspend fun prepare(illustId: Long, onProgress: ((Float) -> Unit)? = null): List<UgoiraFrame>? {
        return try {
            pixivRepository.imageRequests.load(pixivRepository::interactionVersion) { active ->
                withContext(Dispatchers.IO) {
                    val uid = pixivRepository.pixivApi.session.loggedInUid
                    val key = uid to illustId
                    locks[illustId.hashCode() and 15].withLock {
                        active()
                        val cached = synchronized(completed) { completed[key] }
                        if (cached != null && cached.all { it.file.isFile && it.file.length() > 0L }) return@withLock cached
                        val frames = load(uid, illustId, active, onProgress) ?: return@withLock null
                        active()
                        synchronized(completed) {
                            completed[key] = frames
                            if (completed.size > 64) completed.remove(completed.keys.first())
                        }
                        frames
                    }
                }
            }
        } catch (e: CancellationException) {
            currentCoroutineContext().ensureActive()
            null
        }
    }

    private suspend fun load(
        uid: Long,
        illustId: Long,
        active: () -> Unit,
        onProgress: ((Float) -> Unit)?,
    ): List<UgoiraFrame>? {
        val dir = File(context.cacheDir, "ugoira/$uid/$illustId").apply { mkdirs() }
        val zipFile = File(dir, "data.zip")

        // 元数据获取失败/缺帧列表：无本地现场可清理，直接返回
        val (frames, zipUrl) = runCatching {
            val meta = pixivRepository.api.getUgoiraMetadata(illustId)
            val metadata = meta.ugoira_metadata ?: return@runCatching null
            val zipUrl = metadata.archiveUrl(highQuality = false) ?: return@runCatching null
            val frames = metadata.frames.orEmpty()
            if (frames.size !in 1..ANIMATION_FRAME_LIMIT) return@runCatching null
            frames to zipUrl
        }.getOrElse { error ->
            // 元数据请求允许取消，取消时交由调用方协程结束。
            if (error is CancellationException) throw error
            null
        } ?: return null

        if (!zipFile.exists() || zipFile.length() == 0L) {
            try {
                downloadZip(zipUrl, zipFile, active, onProgress)
            } catch (error: Exception) {
                if (error is CancellationException) throw error
                // 直接调用 prepare 的界面依赖 null 表示失败，且取消优先于 I/O 错误。
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "ugoira 下载失败，illustId=$illustId", error)
                return null
            }
        }

        // 损坏包在下一次重试时重新获取，主动取消保留可继续使用的缓存。
        return try {
            UgoiraFrameExtractor.unzip(zipFile, dir, frames, active)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            Log.w(TAG, "ugoira 解压失败，删除损坏 zip（下次重新下载）illustId=$illustId", e)
            runCatching { zipFile.delete() }
            null
        }
    }

    /** 写入同目录独立临时文件，完整接收后原子发布（ATOMIC_MOVE 不支持时降级为普通覆盖）。 */
    private suspend fun downloadZip(
        zipUrl: String, zipFile: File, active: () -> Unit, onProgress: ((Float) -> Unit)?,
    ) {
        val coroutineContext = currentCoroutineContext()
        // 并发下载使用各自的临时文件，避免互相覆盖或清理对方的写入。
        val temporary = File.createTempFile("data-", ".part", zipFile.parentFile)
        try {
            val request = Request.Builder().url(zipUrl).build()
            pixivRepository.imageClient.newCall(request).executeCancellable { response ->
                val body = response.body
                val plan = transferPlan(response.code, 0, response.header("Content-Range"), body.contentLength())
                if (plan !is TransferPlan.Body || !plan.finalSegment || plan.total > ANIMATION_ARCHIVE_BYTES) {
                    throw IOException("Invalid animation response")
                }
                val total = plan.total
                var read = 0L
                var lastPercent = -1
                body.byteStream().use { input ->
                    temporary.outputStream().use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
                        while (true) {
                            coroutineContext.ensureActive()
                            val count = input.read(buffer)
                            active()
                            if (count < 0) break
                            if (!plan.fits(read, count.toLong()) || count > ANIMATION_ARCHIVE_BYTES - read) {
                                throw IOException("Animation archive too large")
                            }
                            output.write(buffer, 0, count)
                            read += count
                            // 按整百分比回调，避免每次读取都触发界面刷新。
                            if (total > 0) {
                                val percent = (read * 100 / total).toInt()
                                if (percent != lastPercent) {
                                    lastPercent = percent
                                    onProgress?.invoke(read.toFloat() / total)
                                }
                            }
                        }
                    }
                }
                if (!plan.complete(read)) {
                    throw IOException("ugoira zip incomplete body")
                }
            }
            // 优先使用原子覆盖移动；若文件系统不支持 ATOMIC_MOVE 则降级为普通覆盖移动。
            active()
            try {
                Files.move(
                    temporary.toPath(),
                    zipFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: java.nio.file.AtomicMoveNotSupportedException) {
                Files.move(
                    temporary.toPath(),
                    zipFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                )
            }
        } finally {
            // 失败或取消仅清理本次下载，保留并发调用已发布的缓存。
            temporary.delete()
        }
    }

    private companion object {
        const val TAG = "UgoiraLoader"
    }
}
