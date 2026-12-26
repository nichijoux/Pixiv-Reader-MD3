package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.download.settleInterruptedDownload
import com.pixiv.reader.core.common.download.DownloadRow
import kotlinx.coroutines.flow.StateFlow
import com.pixiv.reader.core.download.whileAccountActive
import com.pixiv.reader.core.download.ensureDownloadActive
import com.pixiv.reader.core.download.downloadOwner
import com.pixiv.reader.core.download.batchTarget
import com.pixiv.reader.core.download.TransferFile
import com.pixiv.reader.core.download.publishedFile
import com.pixiv.reader.core.download.executeDownload
import com.pixiv.reader.core.download.existingBatchItem
import com.pixiv.reader.core.download.submitOnce
import com.pixiv.reader.core.download.verifyArchive
import com.pixiv.reader.core.common.download.publicationName
import com.pixiv.reader.core.common.download.ownsDownload
import com.pixiv.reader.core.common.download.imageTarget
import com.pixiv.reader.core.common.format.*
import com.pixiv.reader.core.common.media.ANIMATION_ARCHIVE_BYTES
import com.pixiv.reader.core.download.OriginalPage
import com.pixiv.reader.core.download.resolveOriginals
import com.pixiv.reader.core.download.DownloadClaims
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
    private val activeUid: StateFlow<Long>? = null,
    private val current: () -> Boolean,
) : Downloads, AutoCloseable {
    private val root = SupervisorJob()
    private val scope = CoroutineScope(root + Dispatchers.IO)
    private val mutex = Mutex()
    private val slots = Semaphore(2)
    private val running = DownloadClaims<DownloadKey, Job>(mutex)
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
            for (item in saved) {
                settleInterruptedDownload(
                    row = { it.downloadRow(emptyList()) },
                    read = { item },
                    scheduled = { item.key in running },
                    exclusive = { it() },
                    commit = { if (it.validOwner() && it.validTarget()) launch(it) },
                )
            }
        }
        authorBatches.restore()
    }

    override suspend fun startBatch(user: AuthorInfo, options: UserBatchOptions) = authorBatches.start(user, options)
    override suspend fun retryBatch(id: Long) = authorBatches.retry(id)
    override suspend fun cancelBatch(id: Long) = authorBatches.cancel(id)
    override suspend fun dismissBatch(id: Long) = authorBatches.dismiss(id)

    private suspend fun downloadTarget(batch: AuthorBatch, work: Work): BatchItemResult {
        val target = work.batchTarget(batch.options)
        val format = when (target.format) {
            "" -> "original"
            "MARKDOWN" -> "md"
            else -> target.format.lowercase()
        }
        val key = DownloadKey(target.type, target.id, format)
        val id = batch.progress.id
        val job = mutex.withLock {
            if (!current() || !root.isActive) throw CancellationException("Session changed")
            val old = rows.value.find { it.key == key }
            existingBatchItem(
                busy = key in running,
                busyResult = BatchItemResult.SKIPPED,
                sameBatch = old?.batchId == id,
                skipExisting = batch.options.skipExisting,
            ) { old?.state == "done" && old.complete() }?.let { return it }
            val row = if (old != null && old.batchId == id) {
                old.copy(key = key, state = "queued")
            } else {
                Download(key, work, uid, "queued", 0f, batchId = id)
            }
            commit(row)
            launch(row)
            checkNotNull(running[key])
        }
        try {
            job.join()
        } catch (cancelled: CancellationException) {
            if (root.isActive) withContext(NonCancellable) {
                stopTask(key, batchJob = job)
            }
            throw cancelled
        }
        val saved = rows.value.firstOrNull { it.key == key && it.batchId == id }
        return if (saved?.state == "done") BatchItemResult.SAVED else BatchItemResult.FAILED
    }

    override suspend fun enqueue(work: Work, format: String, scope: String) = mutex.withLock {
        check(current() && root.isActive && uid > 0)
        val key = DownloadKey(if (work.isNovel) "novel" else "illust", work.id, format, scope)
        if (work.isNovel) {
            require(work.id > 0 && format in novelFormats && scope.isEmpty())
        } else {
            require(work.isImage)
            val animation = format.takeUnless { it == "original" }?.also {
                require(work.kind == Kind.UGOIRA && it in setOf("zip", "gif", "mp4"))
            }
            val page = scope.takeIf(String::isNotEmpty)?.toInt()
            require(page == null || work.pageCount > 0)
            require(key.target == imageTarget(work.id, animation?.uppercase(), page, work.pageCount))
        }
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
        val part = staging?.part(when {
            work.isNovel -> "book.part"
            key.format == "original" -> "image-${key.scope.toIntOrNull() ?: index}.part"
            else -> "animation.part"
        })
        return publishedFile(path, part)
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

    private suspend fun schedule(key: DownloadKey, work: Work, chapters: List<Chapter>?, retry: Download? = null) {
        require(key.target.supported)
        submitOnce(
            target = key.target,
            read = { rows.value.find { it.key == key } },
            row = { it.downloadRow(batches.value) },
            retry = retry,
            complete = { old ->
                retry == null && old?.state == "done" && old.chapters == chapters && old.copy(work = work).complete()
            },
            scheduled = { key in running },
            pending = { old ->
                // 新键实例标识本次执行，进度副本沿用该实例，旧对话框不能取消同键的下一次执行。
                retry?.copy(key = key.copy(), state = "queued", batchId = null)
                    ?: Download(key, work, uid, "queued", 0f, old?.takeIf { it.chapters == chapters }?.files.orEmpty(),
                        old?.staging, chapters)
            },
            write = { row ->
                if (row != null) commit(row) else {
                    store.remove(key)
                    rows.update { all -> all.filterNot { it.key == key } }
                }
            },
            schedule = ::launch,
        )
    }

    override suspend fun retry(key: DownloadKey, expected: Download?) = mutex.withLock {
        check(current() && root.isActive)
        val old = rows.value.find { it.key == key } ?: return@withLock
        if (expected != null && expected !== old) return@withLock
        if (!old.validOwner() || !old.validTarget()) return@withLock
        schedule(key, old.work, old.chapters, retry = old)
    }

    override suspend fun cancel(key: DownloadKey, expected: Download?) {
        stopTask(key, expected)
    }

    private suspend fun stopTask(key: DownloadKey, expected: Download? = null, batchJob: Job? = null) {
        val (job, attempt) = mutex.withLock {
            val row = rows.value.find { it.key == key } ?: return
            val job = running[key] ?: return
            if (expected != null && expected.key !== row.key || batchJob != null && batchJob !== job) return
            job to row.key
        }
        settleInterruptedDownload(
            row = { row -> DownloadRow(key.target, row.state, batchJob == null && row.managedBy(batches.value)) },
            read = { rows.value.find { it.key === attempt }?.takeIf { it.validOwner() } },
            cancel = {
                job.cancelAndJoin()
                true
            },
            exclusive = { block ->
                mutex.withLock {
                    running.release(key, job)
                    key !in running && block()
                }
            },
            commit = { commit(it.copy(state = "cancelled")) },
        )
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
        checkConnection: () -> Unit, worker: Job,
    ): Download {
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
        running.launchTask(scope, key) {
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
                if (next.state == "failed" || next.state == "done") running.release(key, worker)
            }
            var latest = row.copy(state = "running")
            whileAccountActive(activeUid, row.owner, { row.validOwner() }) {
                slots.withPermit {
                    var staging: DownloadStaging? = null
                    executeDownload(
                        checkOwner = { ensureDownloadActive() },
                        prepare = { DownloadStaging.reopen(row.staging, requireNotNull(downloadOwner())).also { staging = it } },
                        recover = { previous -> latest.takeIf { it.complete(previous) } },
                        transfer = { previous ->
                            val target = previous ?: DownloadStaging.create(outputDirectory(row.work), uid)
                            staging = target
                            latest = latest.copy(staging = target.path.toString())
                            write(latest)
                            withConnection { checkConnection ->
                                export(latest, target, checkConnection) { part, name, index, progress ->
                                    latest = publish(latest, target, part, name, index, progress, checkConnection, worker)
                                }
                            }
                            latest
                        },
                        confirm = { _, published ->
                            check(published.complete(staging))
                            // 完成状态可见时不能再留下本次暂存目录。若随后落库中断，预记目标仍可恢复。
                            staging?.discard()
                            write(published.copy(state = "done", progress = 1f, staging = null))
                        },
                        failed = { write(latest.copy(state = "failed")) },
                    )
                }
            }
        }
    }

    private fun outputDirectory(work: Work): Path {
        val prefs = library.preferences.value
        val folder = if (prefs.outputFolder.isBlank()) defaultOutput else Path.of(prefs.outputFolder)
        val root = Files.createDirectories(folder).toRealPath()
        if (work.isNovel) return root
        val directory = prefs.settings.imageDownload
            .authorFolder(work.creator.name, work.creator.id) ?: return root
        val target = root.resolve(publicationName(directory))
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
            val filename = prefs.settings.renderNovelExportName(work.title, work.creator.name, work.id,
                work.seriesTitle, work.date, work.favorites, seriesExport = chapters != null, extension = format)
            staging.writeBook(checkConnection, write = { target ->
                if (chapters == null) writeBook(work, books.read(work.id, ""), format, target, media)
                else {
                    val parts = readSeries(books, work, chapters, staging, checkConnection) { progress ->
                        checkConnection()
                        rows.update { all -> all.map { if (it.key == key) it.copy(progress = progress) else it } }
                    }
                    writeChapters(work, parts, work.title, format, target, media)
                }
            }) { saved(it, filename, 0, 1f) }
        } else if (format == "original") {
            val originals = resolveOriginals(
                cached = work,
                expectedCount = work.pageCount,
                selected = key.scope.takeIf(String::isNotEmpty)?.toInt(),
                count = Work::pageCount,
                pages = Work::originals,
                url = { it },
            ) { catalog.detail(work).also { require(it.id == key.id && it.isImage) } }
            val item = originals.work
            val config = prefs.settings.imageDownload
            originals.download(active = { checkConnection() }, saved = { row.hasFile(it, staging) }) { page, url ->
                require(url.isNotBlank())
                val filename = config.fileName(
                    item.title, item.creator.name, item.creator.id, item.id, page.index, page.total, item.date,
                    item.favorites, inferImageExtension(url))
                val file = staging.part("image-${page.index}.part")
                transfer(url, file, row, page, checkConnection)
                saved(file, filename, page.slot, (page.slot + 1f) / page.count)
            }
        } else {
            require(work.kind == Kind.UGOIRA && format in setOf("zip", "gif", "mp4"))
            val info = catalog.animation(work.id)
            val file = staging.part("animation.part")
            val filename = "${sanitizeFileName(work.title)}_${work.id}.$format"
            if (format == "zip") {
                transfer(info.zip, file, row, null, checkConnection)
                verifyArchive({ Files.deleteIfExists(file) }) {
                    AnimationArchive.validate(file, info, checkConnection)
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
        url: String, part: Path, row: Download, page: OriginalPage?, checkConnection: () -> Unit,
    ) {
        require(!Files.isSymbolicLink(part))
        val offset = if (Files.isRegularFile(part)) Files.size(part) else 0L
        val limit = if (row.key.format == "zip") ANIMATION_ARCHIVE_BYTES.toLong() else Long.MAX_VALUE
        val target = TransferFile(offset, limit, { Files.size(part) }) { append ->
            Files.newOutputStream(part,
                StandardOpenOption.CREATE, StandardOpenOption.WRITE, LinkOption.NOFOLLOW_LINKS,
                if (append) StandardOpenOption.APPEND else StandardOpenOption.TRUNCATE_EXISTING,
            ).buffered()
        }
        target.use {
            var reported = -1f
            media.stream(url, offset) { bytes, size, total, partial ->
                checkConnection()
                val done = target.write(bytes, size, total, partial)
                if (total > 0) {
                    val progress = page?.fraction(done, total) ?: (done.toFloat() / total).coerceIn(0f, 1f)
                    if (progress - reported >= 0.01f) {
                        reported = progress
                        rows.update { all -> all.map { if (it.key == row.key) it.copy(progress = progress) else it } }
                    }
                }
            }
        }
        checkConnection()
        target.verify()
    }

    override fun close() = root.cancel()
    suspend fun stop() = root.cancelAndJoin()
}

// 调用方在队列锁内登记懒启动任务，取消和进度写回都通过同一个 Job 确认身份。
internal fun <K> DownloadClaims<K, Job>.launchTask(
    scope: CoroutineScope,
    key: K,
    block: suspend CoroutineScope.() -> Unit,
) {
    val keys = listOf(key)
    val task = scope.launch(start = CoroutineStart.LAZY) {
        whileClaimed(keys, coroutineContext.job) { block() }
    }
    if (!claimAll(keys, task)) {
        task.cancel()
        error("Already claimed")
    }
    if (!task.start()) release(key, task)
}
