package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.common.download.publishOrRollback
import com.pixiv.reader.core.download.exportAnimation
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.download.readOnConnection
import com.pixiv.reader.core.download.transferTo
import com.pixiv.reader.core.download.settleInterruptedDownload
import com.pixiv.reader.core.common.download.DownloadRow
import kotlinx.coroutines.flow.StateFlow
import com.pixiv.reader.core.download.whileAccountActive
import com.pixiv.reader.core.download.ensureDownloadActive
import com.pixiv.reader.core.download.downloadOwner
import com.pixiv.reader.core.download.batchTarget
import com.pixiv.reader.core.download.publishedFile
import com.pixiv.reader.core.download.executeDownload
import com.pixiv.reader.core.download.existingBatchItem
import com.pixiv.reader.core.download.submitOnce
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
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap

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
    private val transfers = ConcurrentHashMap<DownloadKey, MutableStateFlow<Float>>()
    override fun progress(key: DownloadKey): StateFlow<Float>? = transfers[key]

    private val authorBatches = DesktopBatches(uid, store, scope, current, unmetered, ::downloadTarget) { query, cursor ->
        readOnConnection(connectionVersion, current, retryCancelledCall = true) { catalog.fetch(query, cursor) }
    }
    override val batches = authorBatches.progress

    suspend fun start() {
        mutex.withLock {
            check(current() && root.isActive)
            require(running.isEmpty())
            val saved = store.queue().filter { it.owner == uid }
            saved.forEach(::syncProgress)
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
                // 新键实例标识本次执行，发布文件沿用该实例，旧对话框不能取消同键的下一次执行。
                retry?.copy(key = key.copy(), state = "queued", batchId = null)
                    ?: Download(key, work, uid, "queued", 0f, old?.takeIf { it.chapters == chapters }?.files.orEmpty(),
                        old?.staging, chapters)
            },
            write = { row ->
                if (row != null) commit(row) else {
                    store.remove(key)
                    transfers.remove(key)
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
            commit = { commit(it.copy(state = "cancelled", progress = progress(it.key)?.value ?: it.progress)) },
        )
    }

    override suspend fun forget(key: DownloadKey, expected: Download?, deleteFiles: Boolean): DownloadFileReview? {
        if (expected == null && !deleteFiles) stopTask(key)
        val row = expected ?: rows.value.find { it.key == key } ?: return null
        if (row.key != key) return null
        try {
            remove(row, deleteFiles)
        } catch (review: UnverifiedFiles) {
            return DownloadFileReview(review.fingerprints.keys.map(Path::toString)) {
                remove(row, true, review.fingerprints)
            }
        }
        return null
    }

    private suspend fun remove(
        row: Download, deleteFiles: Boolean, confirmed: Map<Path, String> = emptyMap(),
    ) = mutex.withLock {
        check(current() && root.isActive)
        val key = row.key
        if (rows.value.none { it === row }) return@withLock
        if (key in running || !row.validOwner() || !row.downloadRow(batches.value).canRemove) return@withLock
        if (deleteFiles) {
            check(row.validTarget())
            checkNotNull(store as? DesktopFileStore).removeSaved(
                row, cleanup = {
                    DownloadStaging.reopen(row.staging, uid, strict = true)?.discardStrict()
                },
                legacyTarget = { index, file -> row.matchesExport(index, file) },
                confirmed = confirmed,
            ) { row.validOwner() }
        } else {
            store.remove(key)
        }
        transfers.remove(key)
        rows.update { all -> all.filterNot { it.key == key } }
        if (!deleteFiles) DownloadStaging.reopen(row.staging, uid)?.discard()
    }

    private fun Download.matchesExport(index: Int, file: Path): Boolean {
        val prefs = library.preferences.value
        val output = prefs.outputFolder.takeIf { it.isNotBlank() }?.let { Path.of(it) } ?: defaultOutput
        val root = output.toRealPath()
        val config = prefs.settings.imageDownload
        val author = if (work.isImage) config.authorFolder(work.creator.name, work.creator.id) else null
        if (file.parent != (author?.let { root.resolve(publicationName(it)) } ?: root)) return false
        val name = file.fileName.toString()
        val expected = when {
            work.isNovel -> prefs.bookName(work, key.format, chapters != null)
            key.format == "original" -> {
                val page = key.scope.toIntOrNull() ?: index
                if (page !in 0 until work.pageCount) return false
                config.fileName(work.title, work.creator.name, work.creator.id, work.id, page, work.pageCount,
                    work.date, work.favorites, inferImageExtension(work.originals.getOrNull(page) ?: name))
            }
            else -> "${sanitizeFileName(work.title)}_${work.id}.${key.format}"
        }
        if (name == publicationName(expected)) return true
        val collision = name.substringBeforeLast('.').substringAfterLast(" (").removeSuffix(")").toIntOrNull()
        return collision != null && collision in 1..9999 && name == publicationName(expected, collision)
    }

    private fun Preferences.bookName(work: Work, format: String, series: Boolean) =
        settings.renderNovelExportName(work.title, work.creator.name, work.id, work.seriesTitle, work.date,
            work.favorites, seriesExport = series, extension = format)

    private suspend fun commit(row: Download) {
        require(row.owner == uid)
        store.put(row)
        present(row)
    }

    private fun syncProgress(row: Download) {
        if (row.state == "running") {
            transfers.getOrPut(row.key) { MutableStateFlow(row.progress) }.value = row.progress
        } else {
            transfers.remove(row.key)
        }
    }

    private fun present(row: Download) {
        syncProgress(row)
        rows.update { others ->
            val index = others.indexOfFirst { it.key == row.key }
            if (index < 0) listOf(row) + others else others.toMutableList().apply { set(index, row) }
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
                publishOrRollback(
                    publish = {
                        staging.publish(part, name) { file ->
                            val next = row.withFile(index, file, progress)
                            if (store is DesktopFileStore) store.reserve(next, index, part) else store.put(next)
                            checkConnection()
                            next
                        }
                    },
                    rollback = { store.put(row) },
                ).also(::present)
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
                            readOnConnection(connectionVersion, current, retryCancelledCall = true) { checkConnection ->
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

    // 重复下载到同一目录时避免为已存在的目录触发异常，仍逐次核对真实路径。
    private fun Path.ensureDirectory(): Path {
        if (!Files.isDirectory(this, NOFOLLOW_LINKS)) Files.createDirectories(this)
        return toRealPath()
    }

    private fun outputDirectory(work: Work): Path {
        val prefs = library.preferences.value
        val folder = if (prefs.outputFolder.isBlank()) defaultOutput else Path.of(prefs.outputFolder)
        val root = folder.ensureDirectory()
        if (work.isNovel) return root
        val directory = prefs.settings.imageDownload
            .authorFolder(work.creator.name, work.creator.id) ?: return root
        val target = root.resolve(publicationName(directory))
        require(!Files.isSymbolicLink(target) && target.normalize().parent == root)
        return target.ensureDirectory().also { require(it.parent == root) }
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
            val filename = prefs.bookName(work, format, chapters != null)
            staging.writeBook(checkConnection, write = { target ->
                if (chapters == null) writeBook(work, books.readForExport(work.id), format, target, media)
                else {
                    val parts = readSeries(books, work, chapters, staging, checkConnection) { progress ->
                        checkConnection()
                        transfers[key]?.value = progress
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
            // 原包直接续写到文件，转码从内存读压缩帧，不在输出目录留下额外副本。
            exportAnimation<ByteArray?, AnimationArchive?>(
                UgoiraExportFormat.from(format.uppercase()), active = checkConnection,
                fetch = {
                    if (format == "zip") {
                        transfer(info.zip, file, row, null, checkConnection)
                        null
                    } else media.read(info.zip, ANIMATION_ARCHIVE_BYTES)
                },
                discard = { if (it == null) Files.deleteIfExists(file) },
                unpack = { bytes ->
                    if (bytes == null) {
                        AnimationArchive.validate(file, info, checkConnection)
                        null
                    } else AnimationArchive.decode(bytes, info)
                },
                saveArchive = { _, _ -> saved(file, filename, 0, 1f) },
                encode = { decoded, progress ->
                    val frames = requireNotNull(decoded)
                    Files.deleteIfExists(file)
                    try {
                        if (format == "gif") frames.writeGif(file, progress) else frames.writeMp4(file, progress)
                        saved(file, filename, 0, 1f)
                    } finally {
                        Files.deleteIfExists(file)
                    }
                },
                encodingStart = 0,
                report = { percent ->
                    transfers[key]?.value = percent / 100f
                },
            )
        }
    }

    private suspend fun transfer(
        url: String, part: Path, row: Download, page: OriginalPage?, checkConnection: () -> Unit,
    ) {
        val limit = if (row.key.format == "zip") ANIMATION_ARCHIVE_BYTES.toLong() else Long.MAX_VALUE
        transferTo(part, limit, checkConnection) { target ->
            var reported = -1f
            media.stream(url, target.offset) { bytes, size, total, partial ->
                checkConnection()
                val done = target.write(bytes, size, total, partial)
                if (total > 0) {
                    val progress = page?.fraction(done, total) ?: (done.toFloat() / total).coerceIn(0f, 1f)
                    if (progress - reported >= 0.01f) {
                        reported = progress
                        transfers[row.key]?.value = progress
                    }
                }
            }
        }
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
