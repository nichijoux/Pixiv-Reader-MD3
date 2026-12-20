package com.pixiv.reader.core.download

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException

/**
 * 插画单页下载器：先写入 `.part`（支持 Range 续传）再替换 `filesDir/Downloads/pixiv_{id}/p_{n}.jpg`。
 * - 正常模式：仅当正式文件非空且无 `.part` 残留时跳过（同时存在 `.part` 说明页曾被中断或需修复，继续完成并替换）。
 * - 强制重下模式：不提前删除已有正式文件，下载到 `.part`（失败重试仍可续传）并在完整落盘后原子替换。
 */
@Singleton
class IllustPageDownloader @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val progressDownloader: ProgressDownloader,
) {

    suspend fun downloadPage(
        illustId: Long,
        pageIndex: Int,
        url: String,
        forceOverwrite: Boolean = false,
        keepPublished: Boolean = false,
        onProgress: suspend (done: Long, total: Long) -> Unit = { _, _ -> },
    ): Result<File> {
        val dir = File(context.filesDir, "Downloads/pixiv_$illustId").apply { mkdirs() }
        val target = File(dir, "p_${pageIndex + 1}.jpg")
        val partFile = File(dir, "p_${pageIndex + 1}.jpg.part")
        // 仅在非强制覆写、正式文件非空且无 .part 残留时跳过，与 DownloadIntegrityChecker 契约完全一致
        if (!forceOverwrite && target.exists() && target.length() > 0L && !partFile.exists()) {
            return Result.success(target)
        }
        val name = "pixiv_$illustId/p_${pageIndex + 1}.jpg.part"
        val downloaded = try {
            progressDownloader.download(url, name, onProgress)
        } catch (e: CancellationException) {
            // 重下已发布作品时目录仍归原记录，取消只能回收当前页的临时文件。
            if (keepPublished) partFile.delete()
            throw e
        }
        return downloaded.map { part ->
            if (!part.exists() || part.length() <= 0L) error("downloaded part is empty: ${part.name}")
            val backup = if (target.exists()) File(dir, "p_${pageIndex + 1}.jpg.bak") else null
            if (backup != null) {
                backup.delete()
                if (!target.renameTo(backup)) {
                    target.delete()
                }
            }
            if (!part.renameTo(target)) {
                backup?.renameTo(target)
                error("rename ${part.name} -> ${target.name} failed")
            }
            backup?.delete()
            target
        }
    }
}
