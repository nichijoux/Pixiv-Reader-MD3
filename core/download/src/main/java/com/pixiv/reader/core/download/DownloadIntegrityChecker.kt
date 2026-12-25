package com.pixiv.reader.core.download

import android.content.Context
import android.net.Uri
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileNotFoundException
import javax.inject.Inject
import javax.inject.Singleton

enum class IntegrityResult {
    COMPLETE,
    INCOMPLETE,
    MISSING,
    PERMISSION_REVOKED,
}

/**
 * 已下载产物完整性校验：避免「查看器单页下载也标 done」导致多图缺页被误跳过，
 * 并校验 SAF / MediaStore `content://` URI 可读性与权限是否失效。
 */
@Singleton
class DownloadIntegrityChecker @Inject constructor(
    @param:ApplicationContext private val context: Context,
) {

    fun checkIllust(entry: DownloadEntryEntity?, expectedPageCount: Int): IntegrityResult {
        if (entry == null || entry.status != DownloadEntryEntity.STATUS_DONE) {
            return IntegrityResult.MISSING
        }
        val dirPath = entry.localPath?.takeIf { it.isNotBlank() } ?: return IntegrityResult.MISSING
        val totalPages = if (expectedPageCount > 0) expectedPageCount else entry.pageCount
        return checkIllustDir(File(dirPath), totalPages)
    }

    fun checkNovel(entry: DownloadEntryEntity?): IntegrityResult {
        if (entry == null || entry.status != DownloadEntryEntity.STATUS_DONE) {
            return IntegrityResult.MISSING
        }
        val path = entry.localPath?.takeIf { it.isNotBlank() } ?: return IntegrityResult.MISSING
        if (!path.startsWith("content://")) {
            val file = File(path)
            return if (file.exists() && file.length() > 0L) IntegrityResult.COMPLETE else IntegrityResult.MISSING
        }
        return try {
            val afd = context.contentResolver.openAssetFileDescriptor(Uri.parse(path), "r")
                ?: return IntegrityResult.MISSING
            afd.use { descriptor ->
                // 部分 provider length 返回 UNKNOWN_LENGTH(-1)，仅明确为 0 判不完整
                if (descriptor.length == 0L) IntegrityResult.INCOMPLETE else IntegrityResult.COMPLETE
            }
        } catch (_: SecurityException) {
            IntegrityResult.PERMISSION_REVOKED
        } catch (_: FileNotFoundException) {
            IntegrityResult.MISSING
        } catch (_: Exception) {
            IntegrityResult.MISSING
        }
    }

    companion object {
        fun completePage(dir: File, index: Int): Boolean {
            val file = File(dir, "p_${index + 1}.jpg")
            return file.isFile && file.length() > 0L && !File(dir, "${file.name}.part").exists()
        }

        fun checkIllustDir(dir: File, expectedPageCount: Int): IntegrityResult {
            if (!dir.exists() || !dir.isDirectory) return IntegrityResult.MISSING
            if (expectedPageCount <= 0) return IntegrityResult.INCOMPLETE
            var existingValid = 0
            for (index in 0 until expectedPageCount) {
                if (completePage(dir, index)) existingValid++
            }
            return when {
                existingValid == expectedPageCount -> IntegrityResult.COMPLETE
                existingValid > 0 -> IntegrityResult.INCOMPLETE
                else -> IntegrityResult.MISSING
            }
        }
    }
}
