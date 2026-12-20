package com.pixiv.reader.feature.user.data

import com.pixiv.reader.core.common.format.formatFileSize
import com.pixiv.reader.core.download.DownloadUsage
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class StorageUsage(
    val downloads: Long,
    val checkpoints: Long,
    val orphaned: Long,
    val databases: Long,
    val fonts: Long,
    val other: Long,
    val reclaimable: Long,
) {
    val total get() = downloads + checkpoints + orphaned + databases + fonts + other
}

internal fun storageSize(bytes: Long): String = if (bytes < 1024) "$bytes B" else formatFileSize(bytes)

private fun cacheEntries(dir: File) = dir.walkBottomUp()
    .onEnter { !Files.isSymbolicLink(it.toPath()) }
    .filter { it != dir && !Files.isSymbolicLink(it.toPath()) }

internal fun cacheBytes(dir: File): Long = cacheEntries(dir).filter(File::isFile).sumOf(File::length)

internal fun clearCacheFiles(dir: File) {
    var failed = false
    for (entry in cacheEntries(dir)) {
        if (!entry.delete() && entry.exists()) failed = true
    }
    if (failed) throw IOException("Incomplete cache cleanup")
}

internal suspend fun measureStorage(dataDir: File, downloads: DownloadUsage): StorageUsage {
    val root = dataDir.toPath()
    val excluded = setOf(root.resolve("cache"), root.resolve("code_cache"), root.resolve("files/Downloads"))
    val databases = root.resolve("databases")
    val fonts = root.resolve("files/fonts")
    val job = currentCoroutineContext()
    var dbBytes = 0L
    var fontBytes = 0L
    var otherBytes = 0L
    // 私有数据仅统计可见的文件长度，排除系统代码缓存、单列的缓存和已扫描的下载目录。
    Files.walkFileTree(root, object : SimpleFileVisitor<Path>() {
        override fun preVisitDirectory(dir: Path, attrs: BasicFileAttributes): FileVisitResult {
            job.ensureActive()
            return if (dir in excluded) FileVisitResult.SKIP_SUBTREE else FileVisitResult.CONTINUE
        }

        override fun visitFile(file: Path, attrs: BasicFileAttributes): FileVisitResult {
            if (attrs.isRegularFile) {
                when {
                    file.startsWith(databases) || file.fileName.toString().startsWith("androidx.work.workdb") ->
                        dbBytes += attrs.size()
                    file.startsWith(fonts) -> fontBytes += attrs.size()
                    else -> otherBytes += attrs.size()
                }
            }
            return FileVisitResult.CONTINUE
        }

        override fun visitFileFailed(file: Path, exc: IOException): FileVisitResult {
            if (Files.notExists(file)) return FileVisitResult.CONTINUE
            throw exc
        }
    })
    return StorageUsage(
        downloads = downloads.downloads,
        checkpoints = downloads.checkpoints,
        orphaned = downloads.orphaned,
        databases = dbBytes,
        fonts = fontBytes,
        other = otherBytes + downloads.other,
        reclaimable = downloads.reclaimable,
    )
}
