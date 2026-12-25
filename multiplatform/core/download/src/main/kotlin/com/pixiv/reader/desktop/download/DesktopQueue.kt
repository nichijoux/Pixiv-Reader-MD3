package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.common.download.completeFile
import com.pixiv.reader.core.common.download.mayEnqueue
import com.pixiv.reader.core.common.download.publicationName
import com.pixiv.reader.core.common.download.ownsDownload
import com.pixiv.reader.core.common.format.*
import com.pixiv.reader.core.common.media.ANIMATION_ARCHIVE_BYTES
import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.download.downloadPages
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.BatchItemResult
import com.pixiv.reader.core.common.model.UserBatchOptions
import com.pixiv.reader.shared.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import java.io.BufferedOutputStream
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.StandardOpenOption

/** 按账号创建一个队列。重新登录后恢复未完成记录，旧执行器失去写入资格。 */
class DesktopQueue(
    private val uid: Long,
    private val store: QueueStore,
    private val library: Library,
    private val catalog: Catalog,
    private val books: BookSource,
    private val media: MediaSource,
    private val defaultOutput: Path,
    unmetered: suspend () -> Boolean = { false },
    private val connectionVersion: () -> Long = { 0L },
    private val current: () -> Boolean,
) : Downloads, AutoCloseable {
    private val root = SupervisorJob()
    private val scope = CoroutineScope(root + Dispatchers.IO)
    private val mutex = Mutex()
    private val slots = Semaphore(2)
    private val running = mutableMapOf<DownloadKey, Job>()
    private val rows = MutableStateFlow<List<Download>>(emptyList())
    override val entries = rows.asStateFlow()

    private val authorBatches = DesktopBatches(uid, store, scope, current, unmetered, ::downloadTarget) { query, cursor ->
        withConnection { catalog.fetch(query, cursor) }
    }
    override val batches = authorBatches.progress

    suspend fun start() {
        mutex.withLock {
            check(current() && root.isActive)
            require(running.isEmpty())
            val saved = store.queue().filter { it.owner == uid }
            rows.value = saved
            // 批量任务等调度器检查网络类型后再恢复。
            saved.filter {
                it.batchId == null && DownloadStatus.read(it.state)?.active == true && it.validOwner() && it.validTarget()
            }.forEach { launch(it) }
        }
        authorBatches.restore()
    }

    override suspend fun startBatch(user: AuthorInfo, options: UserBatchOptions) = authorBatches.start(user, options)
    override suspend fun retryBatch(id: Long) = authorBatches.retry(id)
    override suspend fun cancelBatch(id: Long) = authorBatches.cancel(id)
    override suspend fun dismissBatch(id: Long) = authorBatches.dismiss(id)

    private suspend fun downloadTarget(batch: AuthorBatch, work: Work): BatchItemResult {
        val format = when {
            work.isImage -> "original"
            batch.options.novelFormat == "MARKDOWN" -> "md"
            else -> batch.options.novelFormat.lowercase()
        }
        val key = DownloadKey(if (work.isNovel) "novel" else "illust", work.id, format)
        val id = batch.progress.id
        val job = mutex.withLock {
            if (!current() || !root.isActive) throw CancellationException("Session changed")
            if (key in running) return BatchItemResult.SKIPPED
            val old = rows.value.find { it.key == key }
            val complete = old?.state == "done" && old.complete()
            if (complete && old.batchId == id) return BatchItemResult.SAVED
            if (complete && batch.options.skipExisting) return BatchItemResult.SKIPPED
            val row = if (old != null && old.batchId == id && !complete) {
                old.copy(key = key, state = "queued")
            } else {
                Download(key, work, uid, "queued", 0f, batchId = id)
            }
            commit(row)
            launch(row)
            running.getValue(key)
        }
        try {
            job.join()
        } catch (cancelled: CancellationException) {
            if (root.isActive) withContext(NonCancellable) {
                stopTask(key, batchJob = job)
            }
            throw cancelled
        }
        val saved = rows.value.firstOrNull { it.key == key }
        return if (saved?.state == "done") BatchItemResult.SAVED else BatchItemResult.FAILED
    }

    override suspend fun enqueue(work: Work, format: String, scope: String) = mutex.withLock {
        check(current() && root.isActive && uid > 0)
        require(work.id > 0 && (work.isImage || work.isNovel))
        require(format in when {
            work.isNovel -> novelFormats
            work.kind == Kind.UGOIRA -> setOf("original", "zip", "gif", "mp4")
            else -> setOf("original")
        })
        require(scope.isEmpty() || (format == "original" && scope.toIntOrNull()?.let { it in 0 until work.pageCount } == true))
        val key = DownloadKey(if (work.isNovel) "novel" else "illust", work.id, format, scope)
        schedule(key, work, null)
    }

    override suspend fun enqueueSeries(
        work: Work, format: String, chapters: List<Chapter>, complete: Boolean,
    ) = mutex.withLock {
        check(current() && root.isActive && uid > 0)
        val series = requireNotNull(work.seriesId)
        require(series > 0 && work.isNovel && format in novelFormats)
        val ordered = orderedSeries(chapters)
        val scope = if (complete) "" else ordered.chapterScope()
        val title = work.seriesTitle?.takeIf { it.isNotBlank() } ?: work.title
        schedule(DownloadKey("series", series, format, scope), work.copy(id = series, title = title, seriesTitle = title), ordered)
    }

    private fun Download.validOwner() = ownsDownload(owner, uid, current() && root.isActive)

    private fun Download.hasFile(index: Int, staging: DownloadStaging? = null): Boolean {
        val name = files.getOrNull(index)?.takeIf { it.isNotBlank() } ?: return false
        val path = Path.of(name)
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS) || !completeFile(Files.size(path))) return false
        if (staging == null) return true
        val part = when {
            work.isNovel -> "book.part"
            key.format == "original" -> "image-${key.scope.toIntOrNull() ?: index}.part"
            else -> "animation.part"
        }
        // 已预记路径但还没移走暂存文件时，同名目标可能属于用户。
        return !Files.exists(staging.part(part), LinkOption.NOFOLLOW_LINKS)
    }

    private fun Download.complete(staging: DownloadStaging? = null): Boolean {
        val expected = if (key.format == "original" && key.scope.isEmpty()) {
            maxOf(work.pageCount, work.originals.size, 1)
        } else 1
        return files.size >= expected && files.indices.all { hasFile(it, staging) }
    }

    private fun Download.withFile(index: Int, file: Path, progress: Float): Download {
        val saved = files.toMutableList()
        if (index == saved.size) saved.add(file.toString()) else saved[index] = file.toString()
        return copy(files = saved, progress = progress)
    }

    private suspend fun schedule(key: DownloadKey, work: Work, chapters: List<Chapter>?) {
        val old = rows.value.find { it.key == key }
        require(key.target.supported)
        val same = old?.chapters == chapters
        val files = if (same) old?.files.orEmpty() else emptyList()
        val complete = same && old?.state == "done" && old.copy(work = work).complete()
        val managed = old?.managedBy(batches.value) == true
        if (!mayEnqueue(old?.state, managed, key in running, complete)) return
        val row = Download(key, work, uid, "queued", 0f, files, old?.staging, chapters)
        commit(row)
        launch(row)
    }

    override suspend fun retry(key: DownloadKey, expected: Download?) = mutex.withLock {
        check(current() && root.isActive)
        val old = rows.value.find { it.key == key } ?: return@withLock
        if (expected != null && expected !== old) return@withLock
        if (key in running || !old.validOwner() || !old.downloadRow(batches.value).canRetry) return@withLock
        // 每次重试新建键实例。进度副本沿用该实例，旧对话框不能取消同键的下一次执行。
        val row = old.copy(key = key.copy(), state = "queued", batchId = null)
        commit(row)
        launch(row)
    }

    override suspend fun cancel(key: DownloadKey, expected: Download?) {
        stopTask(key, expected)
    }

    private suspend fun stopTask(key: DownloadKey, expected: Download? = null, batchJob: Job? = null) {
        val (job, attempt) = mutex.withLock {
            val row = rows.value.find { it.key == key } ?: return
            val job = running[key] ?: return
            if (expected != null && expected.key !== row.key) return
            if (batchJob != null && batchJob !== job) return
            if (!row.validOwner() || !key.target.canCancel(row.state, batchJob == null && row.managedBy(batches.value))) return
            job to row.key
        }
        job.cancelAndJoin()
        mutex.withLock {
            val row = rows.value.find { it.key === attempt } ?: return@withLock
            if (running[key] === job) running.remove(key)
            if (row.validOwner() && key !in running && DownloadStatus.read(row.state)?.active == true) {
                commit(row.copy(state = "cancelled"))
            }
        }
    }

    override suspend fun forget(key: DownloadKey, expected: Download?) {
        if (expected == null) stopTask(key)
        mutex.withLock {
            check(current() && root.isActive)
            val row = rows.value.find { it.key == key } ?: return@withLock
            if (expected != null && expected !== row) return@withLock
            if (key in running || !row.validOwner() || !row.downloadRow(batches.value).canRemove) return@withLock
            store.remove(key)
            rows.update { all -> all.filterNot { it.key == key } }
            DownloadStaging.reopen(row.staging, uid)?.discard()
        }
    }

    private suspend fun commit(row: Download) {
        require(row.owner == uid)
        store.put(row)
        present(row)
    }

    private fun present(row: Download) {
        rows.update { others ->
            if (others.none { it.key == row.key }) listOf(row) + others
            else others.map { if (it.key == row.key) row else it }
        }
    }

    // 只有下载读取能在连接被替换时续跑。外部取消、切号和同一连接的失败均交回原调用方。
    private suspend fun <T> withConnection(block: suspend (checkConnection: () -> Unit) -> T): T {
        val worker = currentCoroutineContext().job
        while (true) {
            val version = connectionVersion()
            fun checkConnection() {
                worker.ensureActive()
                if (!current() || connectionVersion() != version) throw CancellationException("Connection changed")
            }
            try {
                checkConnection()
                return block(::checkConnection).also { checkConnection() }
            } catch (e: Exception) {
                worker.ensureActive()
                if (!current() || version == connectionVersion()) throw e
            }
        }
    }

    private suspend fun publish(
        row: Download, staging: DownloadStaging, part: Path, name: String, index: Int, progress: Float,
        checkConnection: () -> Unit,
    ): Download {
        val worker = currentCoroutineContext().job
        return mutex.withLock {
            checkConnection()
            if (!row.key.target.canPublish(row.state, running[row.key] === worker && row.validOwner() && row.validTarget())) {
                throw CancellationException("Worker changed")
            }
            // 先持久化目标，再移动同卷暂存文件。界面只接收实际发布的路径。
            withContext(NonCancellable) {
                try {
                    staging.publish(part, name) { file ->
                        val next = row.withFile(index, file, progress)
                        store.put(next)
                        checkConnection()
                        next
                    }
                } catch (failure: Exception) {
                    store.put(row)
                    throw failure
                }.also(::present)
            }
        }
    }

    private fun launch(row: Download) {
        val key = row.key
        val job = scope.launch(start = CoroutineStart.LAZY) {
            val worker = coroutineContext.job
            suspend fun write(next: Download) = mutex.withLock {
                if (running[key] !== worker || !current()) throw CancellationException("Session changed")
                try {
                    commit(next)
                } catch (e: Exception) {
                    if (next.state != "failed" || e is CancellationException) throw e
                    // 存储暂不可写时仍允许本次手动重试，重启按最后持久化的断点恢复。
                    present(next)
                }
                if (next.state == "failed" || next.state == "done") running.remove(key)
            }
            var latest = row.copy(state = "running")
            try {
                slots.withPermit {
                    if (!current()) throw CancellationException("Session changed")
                    val previous = DownloadStaging.reopen(row.staging, uid)
                    if (!latest.complete(previous)) {
                        val staging = previous ?: DownloadStaging.create(outputDirectory(row.work), uid)
                        latest = latest.copy(staging = staging.path.toString())
                        write(latest)
                        withConnection { checkConnection ->
                            export(latest, staging, checkConnection) { part, name, index, progress ->
                                latest = publish(latest, staging, part, name, index, progress, checkConnection)
                            }
                        }
                        check(latest.complete(staging))
                        staging.discard()
                    } else {
                        previous?.discard()
                    }
                    write(latest.copy(state = "done", progress = 1f, staging = null))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (current() && worker.isActive) write(latest.copy(state = "failed"))
            } finally {
                withContext(NonCancellable) {
                    mutex.withLock { if (running[key] === worker) running.remove(key) }
                }
            }
        }
        running[key] = job
        job.start()
    }

    private fun outputDirectory(work: Work): Path {
        val prefs = library.preferences.value
        val folder = if (prefs.outputFolder.isBlank()) defaultOutput else Path.of(prefs.outputFolder)
        val root = Files.createDirectories(folder).toRealPath()
        if (work.isNovel || !prefs.authorFolders) return root
        val target = root.resolve(publicationName(renderIllustAuthorFolder(work.creator.name, work.creator.id)))
        require(!Files.isSymbolicLink(target) && target.normalize().parent == root)
        return Files.createDirectories(target).toRealPath().also { require(it.parent == root) }
    }

    private suspend fun export(
        row: Download,
        staging: DownloadStaging,
        checkConnection: () -> Unit,
        saved: suspend (Path, String, Int, Float) -> Unit,
    ) {
        val work = row.work
        val key = row.key
        val format = key.format
        val prefs = library.preferences.value
        if (row.complete(staging)) return
        if (work.isNovel) {
            require(format in novelFormats)
            val chapters = row.exportChapters()
            val template = if (chapters == null) prefs.novelFileTemplate else prefs.seriesFileTemplate
            val filename = renderNovelExportName(template, work.title, work.creator.name, work.id,
                work.seriesTitle, work.date, work.favorites, seriesExport = chapters != null, extension = format)
            val file = staging.part("book.part")
            Files.newOutputStream(file, StandardOpenOption.WRITE, StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING, LinkOption.NOFOLLOW_LINKS).buffered().use { target ->
                if (chapters == null) writeBook(work, books.read(work.id, ""), format, target, media)
                else {
                    val parts = readSeries(books, work, chapters, staging, checkConnection) { progress ->
                        checkConnection()
                        rows.update { all -> all.map { if (it.key == key) it.copy(progress = progress) else it } }
                    }
                    writeChapters(work, parts, work.title, format, target, media)
                }
            }
            saved(file, filename, 0, 1f)
        } else if (format == "original") {
            val pageIndex = key.scope.takeIf(String::isNotEmpty)?.toInt()
            val ready = work.originals.size >= work.pageCount && if (pageIndex == null) {
                work.originals.isNotEmpty() && work.originals.all(String::isNotBlank)
            } else {
                !work.originals.getOrNull(pageIndex).isNullOrBlank()
            }
            val item = if (ready) work else catalog.detail(work)
            require(item.id == key.id && item.isImage)
            val urls = item.originals
            val indexes = downloadPages(urls.size, maxOf(work.pageCount, item.pageCount), pageIndex)
            val count = indexes.last - indexes.first + 1
            for ((i, page) in indexes.withIndex()) {
                if (row.hasFile(i, staging)) continue
                require(urls[page].isNotBlank())
                val filename = renderIllustFileName(prefs.fileTemplate.ifBlank { IllustFileNameTemplate.DEFAULT },
                    item.title, item.creator.name, item.creator.id, item.id, page, urls.size, item.date,
                    item.favorites, inferImageExtension(urls[page]))
                val file = staging.part("image-$page.part")
                transfer(urls[page], file, row, i, count, checkConnection)
                saved(file, filename, i, (i + 1f) / count)
            }
        } else {
            require(work.kind == Kind.UGOIRA && format in setOf("zip", "gif", "mp4"))
            val info = catalog.animation(work.id)
            val file = staging.part("animation.part")
            val filename = "${sanitizeFileName(work.title)}_${work.id}.$format"
            if (format == "zip") {
                transfer(info.zip, file, row, 0, 1, checkConnection)
                try {
                    AnimationArchive.validate(file, info, checkConnection)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Files.deleteIfExists(file)
                    throw e
                }
                saved(file, filename, 0, 1f)
            } else {
                val frames = AnimationArchive.decode(media.read(info.zip, ANIMATION_ARCHIVE_BYTES), info)
                var lastPercent = 0
                fun onProgress(done: Int, count: Int) {
                    checkConnection()
                    val percent = done * 100 / count
                    if (percent <= lastPercent) return
                    lastPercent = percent
                    rows.update { all -> all.map { if (it.key == key) it.copy(progress = percent / 100f) else it } }
                }
                Files.deleteIfExists(file)
                try {
                    if (format == "gif") frames.writeGif(file, ::onProgress) else frames.writeMp4(file, ::onProgress)
                    saved(file, filename, 0, 1f)
                } finally {
                    // 编码到半途的容器不能按字节续写。只清理本任务暂存区的文件。
                    Files.deleteIfExists(file)
                }
            }
        }
    }

    private suspend fun transfer(
        url: String, part: Path, row: Download, index: Int, count: Int, checkConnection: () -> Unit,
    ) {
        require(!Files.isSymbolicLink(part))
        val offset = if (Files.isRegularFile(part)) Files.size(part) else 0L
        var stream: BufferedOutputStream? = null
        var start = 0L
        var expected = -1L
        var received = 0L
        try {
            var reported = -1f
            media.stream(url, offset) { bytes, size, total, partial ->
                checkConnection()
                require(size in 0..bytes.size)
                if (row.key.format == "zip") {
                    val prefix = if (partial) offset else 0L
                    check(total <= ANIMATION_ARCHIVE_BYTES && size <= ANIMATION_ARCHIVE_BYTES - prefix - received)
                }
                if (stream == null) {
                    start = if (partial) offset else 0L
                    expected = total
                    if (partial && offset > 0L) check(Files.size(part) == offset)
                } else {
                    check(total == expected && start == if (partial) offset else 0L)
                }
                check(size > 0 || (partial && received == 0L && start > 0L && start == total))
                check(total < 0L || (total >= start && size <= total - start - received))
                val target = stream ?: Files.newOutputStream(part,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS,
                    if (partial) StandardOpenOption.APPEND else StandardOpenOption.TRUNCATE_EXISTING,
                ).buffered().also { stream = it }
                target.write(bytes, 0, size)
                received += size
                if (total > 0) {
                    val done = received + start
                    val progress = ((index + done.toFloat() / total) / count).coerceIn(0f, 1f)
                    if (progress - reported >= 0.01f) {
                        reported = progress
                        rows.update { all -> all.map { if (it.key == row.key) it.copy(progress = progress) else it } }
                    }
                }
            }
        } finally {
            stream?.close()
        }
        checkConnection()
        val length = start + received
        check(stream != null && length > 0 && Files.size(part) == length && (expected < 0 || length == expected))
    }

    override fun close() = root.cancel()
    suspend fun stop() = root.cancelAndJoin()
}
