package com.pixiv.reader.core.network.ugoira

import com.pixiv.reader.core.network.download.receiveImage
import com.pixiv.reader.core.common.media.ImageMemory
import android.content.Context
import android.util.Log
import com.pixiv.reader.core.common.media.ANIMATION_ARCHIVE_BYTES
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class UgoiraFrame(val file: File, val delayMs: Int)

/** 仅缓存已完成的帧清单。取消一次载入不会让后续请求复用已取消的任务。 */
@Singleton
class UgoiraLoader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val pixivRepository: PixivRepository,
) {

    private val completed = ImageMemory<Pair<Long, Long>, List<UgoiraFrame>>(slots = 16, limit = 64)

    /**
     * 失败返回 null；成功结果进程内缓存，同 id 重复调用不重新请求。
     * onProgress 在 IO 线程回调（0..1，按整百分比降频），磁盘命中时不回调。
     */
    suspend fun prepare(illustId: Long, onProgress: ((Float) -> Unit)? = null): List<UgoiraFrame>? {
        return try {
            pixivRepository.imageRequests.load(pixivRepository::interactionVersion) { active ->
                withContext(Dispatchers.IO) {
                    val uid = pixivRepository.pixivApi.session.loggedInUid
                    completed.load(uid to illustId, active, valid = { frames ->
                        frames.all { it.file.isFile && it.file.length() > 0L }
                    }) { load(uid, illustId, active, onProgress) }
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

        val (zipUrl, frames) = try {
            val meta = pixivRepository.request { getUgoiraMetadata(illustId) }
            meta.ugoira_metadata?.animationInfo(highQuality = false) ?: return null
        } catch (error: Exception) {
            if (error is CancellationException) throw error
            currentCoroutineContext().ensureActive()
            return null
        }

        if (!zipFile.exists() || zipFile.length() == 0L) {
            try {
                zipFile.publishCache("data-", active) { output ->
                    val bytes = pixivRepository.media.receiveImage(zipUrl, ANIMATION_ARCHIVE_BYTES, output, active, onProgress)
                    if (bytes == 0L) throw IOException("Empty animation archive")
                }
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

    private companion object {
        const val TAG = "UgoiraLoader"
    }
}
