package com.pixiv.reader.feature.user.data

import android.content.Context
import coil.imageLoader
import com.pixiv.reader.core.common.model.StorageReview
import com.pixiv.reader.core.common.model.StorageStore
import com.pixiv.reader.core.download.DownloadStorage
import com.pixiv.reader.core.download.DownloadUsage
import com.pixiv.reader.core.network.feed.FeedSnapshotStore
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.FileVisitResult
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.SimpleFileVisitor
import java.nio.file.attribute.BasicFileAttributes
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal typealias StorageUsage = com.pixiv.reader.core.common.model.StorageUsage

private fun cacheEntries(dir: File, managed: File? = null) = dir.walkBottomUp()
    .onEnter { it != managed && !Files.isSymbolicLink(it.toPath()) }
    .filter { it != dir && !Files.isSymbolicLink(it.toPath()) }

internal suspend fun cacheBytes(dir: File): Long {
    val caller = currentCoroutineContext()
    return cacheEntries(dir).sumOf {
        caller.ensureActive()
        if (it.isFile) it.length() else 0L
    }
}

internal suspend fun clearCacheFiles(dir: File, managed: File? = null) {
    var failed = false
    for (entry in cacheEntries(dir, managed)) {
        currentCoroutineContext().ensureActive()
        if (!entry.delete() && entry.exists()) failed = true
    }
    if (failed) throw IOException("Incomplete cache cleanup")
}

internal suspend fun measureStorage(
    dataDir: File,
    downloads: DownloadUsage,
    cacheDir: File = File(dataDir, "cache"),
): StorageUsage {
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
            job.ensureActive()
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
    val cache = cacheBytes(cacheDir)
    return StorageUsage.measured(
        downloads = downloads.downloads,
        checkpoints = downloads.checkpoints,
        orphaned = downloads.orphaned,
        databases = dbBytes,
        fonts = fontBytes,
        other = otherBytes + downloads.other,
        unusedCheckpoints = downloads.unusedCheckpoints,
        cacheBytes = cache,
    )
}

class AndroidStorage @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val downloads: DownloadStorage,
    private val repository: PixivRepository,
    private val feedSnapshots: FeedSnapshotStore,
) : StorageStore {
    private val review = StorageReview<DownloadUsage>()

    override suspend fun previewBytes() = withContext(Dispatchers.IO) { cacheBytes(context.cacheDir) }

    override suspend fun storageUsage(): StorageUsage {
        review.invalidate()
        val snapshot = downloads.scan()
        val usage = withContext(Dispatchers.IO) { measureStorage(context.dataDir, snapshot, context.cacheDir) }
        return review.record(usage, snapshot)
    }

    @OptIn(coil.annotation.ExperimentalCoilApi::class)
    override suspend fun clearCache() {
        review.invalidate()
        withContext(Dispatchers.IO) {
            repository.imageRequests.clear {
                val loader = context.imageLoader
                val disk = loader.diskCache
                disk?.clear()
                loader.memoryCache?.clear()
                // 已打开的 Coil 缓存需要保留自己的日志文件。
                clearCacheFiles(context.cacheDir, disk?.directory?.toFile())
            }
        }
        feedSnapshots.clearAll()
    }

    override suspend fun cleanUnused(confirmed: StorageUsage): Long {
        val snapshot = review.take(confirmed) ?: return 0L
        return downloads.clean(snapshot)
    }
}
