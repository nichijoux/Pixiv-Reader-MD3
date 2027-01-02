package com.pixiv.reader.desktop

import kotlinx.coroutines.flow.MutableStateFlow
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.common.model.BatchIssue
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.common.model.UserBatchOptions
import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.core.novel.parser.MarkdownNovelParser
import com.pixiv.reader.desktop.download.DesktopQueue
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.shared.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import com.pixiv.reader.testing.DownloadSamples
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DownloadQueueTest {
    @Test fun seriesAndSingleBookWithSameNumberOnlyLockTheirOwnFormatAndScope() {
        val book = work.copy(kind = Kind.NOVEL)
        val series = book.copy(seriesId = book.id)
        val entries = listOf(
            Download(DownloadKey("novel", book.id, "md"), book, 5, "failed", 0f),
            Download(DownloadKey("series", book.id, "epub"), series, 5, "queued", 0f),
            Download(DownloadKey("series", book.id, "md", "chapters:9,8"), series, 5, "running", .5f),
        )
        val projected = entries.exportsFor(book.id, book.id)
        assertEquals(DownloadStatus.FAILED, projected.status("MARKDOWN", null))
        assertEquals(DownloadStatus.PENDING, projected.status("EPUB", ""))
        assertEquals(DownloadStatus.DOWNLOADING, projected.status("MARKDOWN", "chapters:9,8"))
        assertNull(projected.status("MARKDOWN", ""))
        assertNull(projected.status("MARKDOWN", "chapters:8,9"))
        assertNull(projected.status("EPUB", null))
    }

    @Test fun damagedStateDoesNotGrantRetryOrPublishRights() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val media = InterruptedImage().apply { resume = true }
        val key = DownloadKey("illust", work.id, "original")
        try {
            DesktopLibrary(root, 44).use { db ->
                val bad = Download(key, work, db.owner, "unknown", 0f)
                db.put(bad)
                val queue = DesktopQueue(db.owner, db, db, client.catalog, client.books, media, root) { true }
                try {
                    queue.start()
                    queue.retry(key)
                    assertEquals(bad, db.queue().single())
                    assertEquals(-1L, media.offset)
                } finally {
                    queue.stop()
                }
            }
        } finally {
            client.close()
        }
    }

    @Test fun sharedQuotaCountsOnlyDistinctEligibleWorks() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val catalog = object : Catalog by client.catalog {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                check(cursor == null)
                return Page(DownloadSamples.authorWorks.map { id ->
                    work.copy(id = id, kind = if (id == DownloadSamples.animation) Kind.UGOIRA else Kind.ILLUST,
                        adult = id == DownloadSamples.adult)
                }, "next")
            }
        }
        try {
            DesktopLibrary(root, 555L).use { db ->
                val media = InterruptedImage().apply { resume = true }
                val jobs = DesktopQueue(db.owner, db, db, catalog, client.books, media, root, { true }) { true }
                try {
                    jobs.start()
                    jobs.startBatch(author, options.copy(includeManga = false, maxPerCategory = DownloadSamples.quota))
                    val batch = withTimeout(5_000) { jobs.batches.first { !it.single().isActive }.single() }
                    assertEquals(BatchStage.DONE, batch.status)
                    assertEquals(DownloadSamples.quota, batch.completedCount)
                    assertEquals(DownloadSamples.accepted, jobs.entries.value.map { it.key.id }.reversed())
                } finally {
                    jobs.stop()
                }
            }
        } finally {
            client.close()
        }
    }

    @get:Rule val folder = TemporaryFolder()

    private class InterruptedImage : MediaSource {
        var offset = -1L
        val started = CompletableDeferred<Unit>()
        var resume = false

        override suspend fun read(url: String, maxBytes: Int) = error("Streaming only")

        override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
            this.offset = offset
            val bytes = "12345678".toByteArray()
            if (!resume) {
                write(bytes, 3, 8, false)
                started.complete(Unit)
                awaitCancellation()
            } else {
                val tail = bytes.copyOfRange(offset.toInt(), bytes.size)
                write(tail, tail.size, 8, offset > 0)
            }
        }
    }

    private val work = Work(41, Kind.ILLUST, "station", Creator(37, "artist"),
        originals = listOf("https://i.pximg.net/station.jpg"))

    @Test fun changedConnectionResumesOnlyTheUnpublishedPageAndRejectsLateBytes() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val output = root.resolve("out")
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val version = AtomicInteger()
        val calls = mutableListOf<Pair<String, Long>>()
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int) = error("Streaming only")
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
                calls += url to offset
                when {
                    url == "first.jpg" -> write("first".toByteArray(), 5, 5, false)
                    version.get() == 0 -> {
                        write("abc".toByteArray(), 3, 6, false)
                        started.complete(Unit)
                        release.await()
                        write("old".toByteArray(), 3, 6, false)
                    }
                    else -> write("def".toByteArray(), 3, 6, true)
                }
            }
        }
        val book = work.copy(pageCount = 2, originals = listOf("first.jpg", "second.jpg"))
        DesktopLibrary(root, 555).use { db ->
            db.save(Preferences(authorFolders = false))
            val jobs = DesktopQueue(db.owner, db, db, client.catalog, client.books, media, output,
                connectionVersion = { version.get().toLong() }) { true }
            try {
                jobs.start()
                jobs.enqueue(book, "original")
                withTimeout(5_000) { started.await() }
                val first = jobs.entries.value.single()
                assertEquals(.75f, jobs.progress(first.key)?.value)
                assertEquals("first", Files.readString(Path.of(first.files.single())))
                version.addAndGet(2)
                release.complete(Unit)
                val done = withTimeout(5_000) {
                    jobs.entries.first { it.single().state in listOf("done", "failed") }.single()
                }
                assertEquals("done", done.state)
                assertEquals(first.files.single(), done.files.first())
                assertEquals(listOf("first.jpg" to 0L, "second.jpg" to 0L, "second.jpg" to 3L), calls)
                assertEquals(listOf("first", "abcdef"), done.files.map { Files.readString(Path.of(it)) })
                assertEquals(2L, Files.list(output).use { it.count() })
                assertEquals(done, db.queue().single())
            } finally {
                release.complete(Unit)
                jobs.stop()
            }
        }
        client.close()
    }

    @Test fun cancellingEitherAnimationEncoderLeavesOnlyThePublishedZip() = runBlocking {
        val root = folder.root.toPath()
        val output = root.resolve("out")
        val client = DesktopNetwork(root) {}.connection.value
        val pixels = renderIcon(64).use { icon -> requireNotNull(icon.encodeToData()).use { it.bytes } }
        val zip = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { stream ->
                stream.putNextEntry(ZipEntry("a.png"))
                stream.write(pixels)
            }
        }.toByteArray()
        val catalog = object : Catalog by client.catalog {
            override suspend fun animation(id: Long) = AnimationInfo("offline", List(5000) { AnimationFrame("a.png", 45) })
        }
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int) = zip
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
                write(zip, zip.size, zip.size.toLong(), false)
            }
        }
        val animation = work.copy(kind = Kind.UGOIRA)
        try {
            DesktopLibrary(root, 67L).use { db ->
                db.save(Preferences(authorFolders = false))
                val jobs = DesktopQueue(db.owner, db, db, catalog, client.books, media, output) { true }
                try {
                    jobs.start()
                    jobs.enqueue(animation, "zip")
                    val saved = withTimeout(10_000) { jobs.entries.first { it.single().state == "done" }.single() }
                    val original = Path.of(saved.files.single())
                    for (format in listOf("gif", "mp4")) {
                        jobs.enqueue(animation, format)
                        val key = DownloadKey("illust", animation.id, format)
                        withTimeout(15_000) {
                            jobs.entries.first { rows -> rows.any { it.key == key && it.state == "running" } }
                            checkNotNull(jobs.progress(key)).first { it > 0f }
                        }
                        jobs.cancel(key)
                        val cancelled = db.queue().single { it.key == key }
                        assertEquals("cancelled", cancelled.state)
                        assertTrue(cancelled.files.isEmpty())
                        assertFalse(Files.exists(Path.of(cancelled.staging).resolve("animation.part")))
                        jobs.forget(key)
                        assertArrayEquals(zip, Files.readAllBytes(original))
                    }
                    jobs.forget(saved.key)
                    assertEquals(1L, Files.list(output).use { it.count() })
                    assertArrayEquals(zip, Files.readAllBytes(original))
                } finally {
                    jobs.stop()
                }
            }
        } finally {
            client.close()
        }
    }

    @Test fun shortBodyAndInterruptedFinalWriteStayPrivateUntilTheRangeIsConfirmed() = runBlocking {
        val root = folder.root.toPath()
        val output = root.resolve("out")
        val client = DesktopNetwork(root) {}.connection.value
        val offsets = mutableListOf<Long>()
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int) = error("Streaming only")
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
                offsets += offset
                when (offsets.size) {
                    1 -> write("abc".toByteArray(), 3, 6, false)
                    2 -> {
                        write("def".toByteArray(), 3, 6, true)
                        throw java.io.IOException("Interrupted before publishing")
                    }
                    else -> write(byteArrayOf(), 0, 6, true)
                }
            }
        }
        try {
            DesktopLibrary(root, 452).use { db ->
                db.save(Preferences(authorFolders = false))
                val jobs = DesktopQueue(db.owner, db, db, client.catalog, client.books, media, output) { true }
                try {
                    jobs.start()
                    jobs.enqueue(work, "original")
                    for (prefix in listOf("abc", "abcdef")) {
                        val failed = withTimeout(5_000) { jobs.entries.first { it.single().state == "failed" }.single() }
                        assertTrue(failed.files.isEmpty())
                        assertEquals(0L, Files.list(output).use { it.filter(Files::isRegularFile).count() })
                        assertEquals(prefix, Files.readString(Path.of(failed.staging).resolve("image-0.part")))
                        jobs.retry(failed.key)
                    }
                    val done = withTimeout(5_000) { jobs.entries.first { it.single().state == "done" }.single() }
                    assertEquals(listOf(0L, 3L, 6L), offsets)
                    assertEquals("abcdef", Files.readString(Path.of(done.files.single())))
                    assertEquals(1L, Files.list(output).use { it.count() })
                } finally {
                    jobs.stop()
                }
            }
        } finally {
            client.close()
        }
    }

    @Test fun unacknowledgedPublishIsRecoveredWithoutAnotherTransfer() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val output = root.resolve("out")
        val requests = AtomicInteger()
        val stopped = CompletableDeferred<Unit>()
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int) = error("Streaming only")
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
                requests.incrementAndGet()
                write("first".toByteArray(), 5, 5, false)
            }
        }
        try {
            DesktopLibrary(root, 81).use { db ->
                db.save(Preferences(authorFolders = false))
                val interrupted = object : QueueStore by db {
                    override suspend fun put(download: Download) {
                        if (download.files.any { Files.exists(Path.of(it)) }) {
                            stopped.complete(Unit)
                            throw CancellationException("Process interrupted after publishing")
                        }
                        db.put(download)
                    }
                }
                val jobs = DesktopQueue(db.owner, interrupted, db, client.catalog, client.books, media, output) { true }
                try {
                    jobs.start()
                    jobs.enqueue(work, "original")
                    withTimeout(5_000) { stopped.await() }
                } finally {
                    jobs.stop()
                }
                assertEquals("running", db.queue().single().state)
                assertEquals(1L, Files.list(output).use { it.filter(Files::isRegularFile).count() })
            }
            DesktopLibrary(root, 81).use { db ->
                val jobs = DesktopQueue(db.owner, db, db, client.catalog, client.books, media, output) { true }
                try {
                    jobs.start()
                    val done = withTimeout(5_000) { jobs.entries.first { it.single().state == "done" }.single() }
                    assertEquals(1, requests.get())
                    assertEquals("first", Files.readString(Path.of(done.files.single())))
                    assertEquals(1L, Files.list(output).use { it.count() })
                    assertEquals(done, db.queue().single())
                } finally {
                    jobs.stop()
                }
            }
        } finally {
            client.close()
        }
    }

    @Test fun nameTakenWhileRecordingPublicationNeverBecomesOurFile() = runBlocking {
        val root = folder.root.toPath()
        val output = root.resolve("out")
        val client = DesktopNetwork(root) {}.connection.value
        try {
            DesktopLibrary(root, 85).use { db ->
                db.save(Preferences(authorFolders = false))
                var occupant: Path? = null
                val contest = object : QueueStore by db {
                    override suspend fun put(download: Download) {
                        db.put(download)
                        if (download.files.isNotEmpty() && occupant == null) {
                            occupant = Files.writeString(Path.of(download.files.single()), "user copy",
                                java.nio.file.StandardOpenOption.CREATE_NEW)
                        }
                    }
                }
                val jobs = DesktopQueue(db.owner, contest, db, client.catalog, client.books,
                    InterruptedImage().apply { resume = true }, output) { true }
                try {
                    jobs.start()
                    jobs.enqueue(work, "original")
                    val done = withTimeout(5_000) { jobs.entries.first { it.single().state == "done" }.single() }
                    val published = Path.of(done.files.single())
                    assertEquals("12345678", Files.readString(published))
                    assertEquals("user copy", Files.readString(requireNotNull(occupant)))
                    assertNotEquals(occupant, published)
                    assertEquals(done, db.queue().single())
                    jobs.forget(done.key)
                    assertEquals(2L, Files.list(output).use { it.count() })
                } finally {
                    jobs.stop()
                }
            }
        } finally {
            client.close()
        }
    }

    @Test fun oldCompressedSnapshotCannotSupplyTheWrongSinglePageOnRestart() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val old = work.copy(pageCount = 3, originals = listOf("one.jpg", "three.jpg"))
        val catalog = object : Catalog by client.catalog {
            override suspend fun detail(work: Work) = work.copy(originals = listOf("one.jpg", "two.jpg", "three.jpg"))
        }
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int) = error("Streaming only")
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
                val bytes = url.toByteArray()
                write(bytes, bytes.size, bytes.size.toLong(), false)
            }
        }
        try {
            DesktopLibrary(root, 83).use { db ->
                val key = DownloadKey("illust", old.id, "original", "1")
                db.put(Download(key, old, db.owner, "running", 0f))
                val jobs = DesktopQueue(db.owner, db, db, catalog, client.books, media, root.resolve("out")) { true }
                try {
                    jobs.start()
                    val saved = withTimeout(5_000) {
                        jobs.entries.first { it.single().state in listOf("done", "failed") }.single()
                    }
                    assertEquals("done", saved.state)
                    assertEquals(key, saved.key)
                    assertEquals("two.jpg", Files.readString(Path.of(saved.files.single())))
                } finally {
                    jobs.stop()
                }
            }
        } finally {
            client.close()
        }
    }

    @Test fun pageRecoveryPreservesBothSidesOfAGapAndSkipsCompletedMetadata() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val output = Files.createDirectory(root.resolve("out"))
        val first = Files.writeString(output.resolve("one.jpg"), "one").toString()
        val last = Files.writeString(output.resolve("three.jpg"), "three").toString()
        val calls = mutableListOf<String>()
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int) = error("Streaming only")
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
                calls.add(url)
                write("two".toByteArray(), 3, 3, false)
            }
        }
        val catalog = object : Catalog by client.catalog {
            override suspend fun detail(work: Work): Work = error("Completed item must be restored offline")
        }
        try {
            DesktopLibrary(root, 82).use { db ->
                db.save(Preferences(authorFolders = false))
                val three = work.copy(pageCount = 3, originals = listOf("one.jpg", "two.jpg", "three.jpg"))
                val failed = Download(DownloadKey("illust", work.id, "original"), three, db.owner, "failed", 1f,
                    listOf(first, output.resolve("missing.jpg").toString(), last))
                db.put(failed)
                val jobs = DesktopQueue(db.owner, db, db, catalog, client.books, media, output) { true }
                val saved = try {
                    jobs.start()
                    jobs.enqueue(three, "original")
                    withTimeout(5_000) { jobs.entries.first { it.single().state == "done" }.single() }
                } finally {
                    jobs.stop()
                }
                assertEquals(listOf("two.jpg"), calls)
                assertEquals(listOf("one", "two", "three"), saved.files.map { Files.readString(Path.of(it)) })
                assertEquals(first, saved.files.first())
                assertEquals(last, saved.files.last())
                db.put(saved.copy(state = "running", work = three.copy(originals = emptyList())))
                val restore = DesktopQueue(db.owner, db, db, catalog, client.books, media, output) { true }
                try {
                    restore.start()
                    val done = withTimeout(5_000) {
                        restore.entries.first { it.single().state in listOf("done", "failed") }.single()
                    }
                    assertEquals("done", done.state)
                    assertEquals(saved.files, done.files)
                    assertEquals(listOf("two.jpg"), calls)
                    assertEquals(3L, Files.list(output).use { it.count() })
                } finally {
                    restore.stop()
                }
            }
        } finally {
            client.close()
        }
    }

    @Test fun restartUsesRangeAndNeverOverwritesExistingFile() = runBlocking {
        val root = folder.root.toPath()
        val owner = 123L
        val output = root.resolve("out")
        val requests = InterruptedImage()
        val client = DesktopNetwork(root) {}.connection.value
        fun create(store: DesktopLibrary) =
            DesktopQueue(store.owner, store, store, client.catalog, client.books, requests, output) { true }
        DesktopLibrary(root, owner).use { store ->
            store.save(Preferences(authorFolders = false))
            val queue = create(store)
            queue.start()
            queue.enqueue(work, "original")
            withTimeout(5_000) { requests.started.await() }
            queue.stop()
            assertEquals("running", store.queue().single().state)
        }
        DesktopLibrary(root, owner + 1).use { store ->
            val other = create(store)
            other.start()
            assertTrue(other.entries.value.isEmpty())
            other.stop()
        }
        val existing = output.resolve("station_41_p1.jpg")
        Files.writeString(existing, "keep")
        requests.resume = true
        DesktopLibrary(root, owner).use { store ->
            val queue = create(store)
            queue.start()
            val done = withTimeout(5_000) { queue.entries.first { it.singleOrNull()?.state == "done" }.single() }
            assertEquals(3L, requests.offset)
            assertEquals("keep", Files.readString(existing))
            val file = Path.of(done.files.single())
            assertEquals("12345678", Files.readString(file))
            queue.forget(done.key)
            assertTrue(Files.isRegularFile(file))
            assertTrue(store.queue().isEmpty())
            queue.stop()
        }
        client.close()
    }

    @Test fun switchingAccountStopsEvenALateWriterAndPreservesItsOriginalCheckpoint() = runBlocking {
        val root = folder.root.toPath()
        val network = DesktopNetwork(root) {}
        val owner = network.sources
        val activeUid = MutableStateFlow(11L)
        val started = CompletableDeferred<Unit>()
        val late = CompletableDeferred<Unit>()
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int) = error("Streaming only")
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
                write("123".toByteArray(), 3, 8, false)
                started.complete(Unit)
                try {
                    awaitCancellation()
                } finally {
                    late.complete(Unit)
                    write("stale".toByteArray(), 5, 8, false)
                }
            }
        }
        try {
            DesktopLibrary(root, 11).use { db ->
                val queue = DesktopQueue(db.owner, db, db, owner.catalog, owner.books, media, root,
                    connectionVersion = { owner.connection.version }, activeUid = activeUid, current = owner::isCurrent)
                try {
                    queue.start()
                    queue.enqueue(work, "original")
                    withTimeout(5_000) { started.await() }
                    network.logout()
                    assertFalse(owner.isCurrent())
                    activeUid.value = 0L
                    withTimeout(5_000) { late.await() }
                } finally {
                    queue.stop()
                }
                assertTrue(late.isCompleted)
                val row = db.queue().single()
                assertEquals("running", row.state)
                assertTrue(row.files.isEmpty())
                assertEquals("123", Files.readString(Path.of(row.staging!!).resolve("image-0.part")))
            }
            DesktopLibrary(root, 22).use { assertTrue(it.queue().isEmpty()) }
            DesktopLibrary(root, 11).use { db ->
                val fresh = network.sources
                val resumed = InterruptedImage().apply { resume = true }
                val queue = DesktopQueue(db.owner, db, db, fresh.catalog, fresh.books, resumed, root) { true }
                try {
                    queue.start()
                    val done = withTimeout(5_000) { queue.entries.first { it.single().state == "done" }.single() }
                    assertEquals(3L, resumed.offset)
                    assertEquals("12345678", Files.readString(Path.of(done.files.single())))
                } finally {
                    queue.stop()
                }
            }
        } finally {
            network.connection.value.close()
        }
    }

    private val author = AuthorInfo(37, "artist", null, null, null)
    private val options = UserBatchOptions(true, true, false, "EPUB", 2, true, true, true)

    @Test fun legacyBatchResumesWithFailedPositionsAndRetryReplacesCheckpoint() = runBlocking {
        val root = folder.root.toPath()
        val progress = com.pixiv.reader.core.common.model.BatchProgress(
            57, author.id, "artist", null, false, BatchStage.RUNNING, discoveredCount = 5,
            completedCount = 1, failedCount = 1,
        )
        val old = AuthorBatch(555, options, progress, scanned = true,
            remaining = listOf(work, work.copy(id = 42), work.copy(id = 43)), failed = listOf(work.copy(id = 40)))
        val next = old.copy(progress = progress.copy(failedCount = 2, skippedCount = 1),
            remaining = old.remaining.drop(2), failed = old.failed + work)
        DesktopLibrary(root, 555).use { db ->
            db.putBatch(old)
            db.checkpointBatch(old.copy(progress = progress.copy(failedCount = 2)), failedItem = true)
            db.checkpointBatch(next, failedItem = false)
        }
        DesktopLibrary(root, 555).use { db ->
            assertEquals(next, db.batches().single())
            val retry = next.copy(progress = next.progress.copy(status = BatchStage.QUEUED, failedCount = 0),
                remaining = next.remaining + next.failed, failed = emptyList())
            db.putBatch(retry)
            assertEquals(retry, db.batches().single())
            db.checkpointBatch(retry.copy(progress = retry.progress.copy(completedCount = 2)), failedItem = false)
            assertEquals(listOf(40L, work.id), db.batches().single().remaining.map { it.id })
            db.removeBatch(progress.id)
            assertTrue(db.batches().isEmpty())
        }
    }

    @Test fun batchRestartCountsItsOwnPublishedFileEvenWhenSkipExistingIsOff() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val key = DownloadKey("illust", work.id, "original")
        val published = Files.writeString(root.resolve("saved.jpg"), "original")
        val media = InterruptedImage().apply { resume = true }
        val batchId = 57L
        val progress = com.pixiv.reader.core.common.model.BatchProgress(
            batchId, author.id, "artist", null, false, BatchStage.RUNNING, discoveredCount = 1,
        )
        try {
            DesktopLibrary(root, 555).use { db ->
                db.put(Download(key, work, db.owner, "done", 1f, listOf(published.toString()), batchId = batchId))
                db.putBatch(AuthorBatch(db.owner, options.copy(skipExisting = false, unmeteredOnly = false), progress,
                    scanned = true, remaining = listOf(work)))
            }
            DesktopLibrary(root, 555).use { db ->
                val queue = DesktopQueue(db.owner, db, db, client.catalog, client.books, media, root) { true }
                try {
                    queue.start()
                    val done = withTimeout(5_000) { queue.batches.first { it.single().status == BatchStage.DONE }.single() }
                    assertEquals(1, done.completedCount)
                    assertEquals(0, done.skippedCount)
                    assertEquals(-1L, media.offset)
                    assertEquals("original", Files.readString(published))
                    assertEquals(listOf(published.toString()), db.queue().single().files)
                } finally {
                    queue.stop()
                }
            }
        } finally {
            client.close()
        }
    }

    @Test fun batchDiscardsLatePageAndRealFailureWaitsForManualRetry() = runBlocking {
        val root = folder.root.toPath()
        val network = DesktopNetwork(root) {}
        val sources = network.sources
        val entered = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val requests = AtomicInteger()
        val offsets = mutableListOf<Long>()
        val catalog = object : Catalog by sources.catalog {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                if (requests.incrementAndGet() == 1) {
                    entered.complete(Unit)
                    release.await()
                    return Page(listOf(work.copy(id = 777)))
                }
                return Page(listOf(work))
            }
        }
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int) = error("Streaming only")
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
                offsets += offset
                if (offset == 0L) {
                    write("abc".toByteArray(), 3, 6, false)
                    throw java.io.IOException("Offline")
                }
                write("def".toByteArray(), 3, 6, true)
            }
        }
        DesktopLibrary(root, 11).use { db ->
            val queue = DesktopQueue(db.owner, db, db, catalog, sources.books, media, root, { true },
                connectionVersion = { sources.connection.version }) { true }
            try {
                queue.start()
                queue.startBatch(author, options.copy(includeManga = false))
                withTimeout(5_000) { entered.await() }
                network.applyNetwork(Preferences(proxyHost = "localhost", proxyPort = 7890))
                release.complete(Unit)
                val batch = withTimeout(5_000) { queue.batches.first { !it.single().isActive }.single() }
                assertEquals(BatchStage.PARTIAL_FAILED, batch.status)
                assertEquals(1, batch.failedCount)
                assertEquals(listOf(0L), offsets)
                assertEquals("failed", db.queue().single().state)
                assertEquals(work.id, db.queue().single().key.id)
                network.applyNetwork(Preferences())
                queue.retryBatch(batch.id)
                val done = withTimeout(5_000) { queue.batches.first { it.single().status == BatchStage.DONE }.single() }
                assertEquals(1, done.completedCount)
                assertEquals(0, done.failedCount)
                assertEquals(2, requests.get())
                assertEquals(listOf(0L, 3L), offsets)
                assertEquals("abcdef", Files.readString(Path.of(db.queue().single().files.single())))
            } finally {
                release.complete(Unit)
                queue.stop()
                network.connection.value.close()
            }
        }
    }

    @Test fun authorBatchFiltersBeforeQuotaAndRestartsOnItsOwnAccount() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val requests = InterruptedImage()
        val calls = mutableListOf<String>()
        val catalog = object : Catalog by client.catalog {
            override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
                calls += query.contentType + (cursor ?: "")
                return when {
                    query.contentType == "manga" -> Page(listOf(work, work.copy(id = 12, kind = Kind.MANGA)))
                    cursor == null -> Page(listOf(
                        work.copy(id = 88, adult = true), work.copy(id = 89, kind = Kind.UGOIRA),
                        work.copy(id = 90, creator = Creator(999, "other")), work, work,
                    ), "2")
                    else -> Page(listOf(work.copy(id = 48), work.copy(id = 49)), "3")
                }
            }
        }
        fun queue(store: DesktopLibrary, metered: Boolean = false) = DesktopQueue(
            store.owner, store, store, catalog, client.books, requests, root, { !metered },
        ) { true }
        DesktopLibrary(root, 555L).use { db ->
            val jobs = queue(db, true)
            jobs.start()
            jobs.startBatch(author, options)
            jobs.startBatch(author, options)
            withTimeout(5_000) { jobs.batches.first { it.single().status == BatchStage.WAITING_NETWORK } }
            assertTrue(calls.isEmpty())
            jobs.stop()
        }
        DesktopLibrary(root, 555L).use { db ->
            val jobs = queue(db)
            jobs.start()
            withTimeout(5_000) { requests.started.await() }
            jobs.stop()
            assertEquals(listOf("illust", "illust2", "manga"), calls)
            assertEquals(3, db.batches().single().progress.discoveredCount)
        }
        DesktopLibrary(root, 556L).use { db ->
            val other = queue(db)
            other.start()
            assertTrue(other.batches.value.isEmpty())
            assertTrue(other.entries.value.isEmpty())
            other.stop()
        }
        requests.resume = true
        DesktopLibrary(root, 555L).use { db ->
            val jobs = queue(db)
            jobs.start()
            val done = withTimeout(5_000) { jobs.batches.first { it.single().status == BatchStage.DONE }.single() }
            assertEquals(3, done.completedCount)
            assertEquals(3, calls.size)
            assertEquals(setOf(41L, 48L, 12L), jobs.entries.value.map { it.key.id }.toSet())
            assertTrue(jobs.entries.value.all { Files.readString(Path.of(it.files.single())) == "12345678" })
            jobs.dismissBatch(done.id)
            assertTrue(db.batches().isEmpty())
            jobs.startBatch(author, options)
            val next = withTimeout(5_000) { jobs.batches.first { it.single().status == BatchStage.DONE }.single() }
            assertEquals(3, next.skippedCount)
            jobs.stop()
        }
        client.close()
    }

    @Test fun stalledAuthorScanCanRetryAndCancelWithoutPublishing() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val requests = InterruptedImage()
        var stalled = true
        val catalog = object : Catalog by client.catalog {
            override suspend fun fetch(query: Query, cursor: String?) =
                if (stalled) Page<Work>(emptyList(), "loop") else Page(listOf(work))
        }
        DesktopLibrary(root, 555L).use { db ->
            val jobs = DesktopQueue(db.owner, db, db, catalog, client.books, requests, root, { true }) { true }
            jobs.start()
            jobs.startBatch(author, options)
            val failed = withTimeout(5_000) { jobs.batches.first { it.single().status == BatchStage.FAILED }.single() }
            assertEquals(BatchIssue.SCAN_STALLED, failed.lastErrorCode)
            assertTrue(jobs.entries.value.isEmpty())
            stalled = false
            jobs.retryBatch(failed.id)
            withTimeout(5_000) { requests.started.await() }
            jobs.cancelBatch(failed.id)
            assertEquals(BatchStage.CANCELLED, db.batches().single().progress.status)
            assertEquals("cancelled", db.queue().single().state)
            assertTrue(db.queue().single().files.isEmpty())
            jobs.stop()
        }
        client.close()
    }

    @Test fun confirmedActionCannotRemoveOrStopAReplacementWithTheSameKey() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val requests = InterruptedImage()
        try {
            DesktopLibrary(root, 555L).use { store ->
                val jobs = DesktopQueue(store.owner, store, store, client.catalog, client.books, requests, root) { true }
                try {
                    jobs.start()
                    jobs.enqueue(work, "original")
                    withTimeout(5_000) { requests.started.await() }
                    val first = jobs.entries.value.single()
                    jobs.cancel(first.key, first.copy(progress = 0f))
                    val cancelled = jobs.entries.value.single()
                    assertEquals("cancelled", cancelled.state)
                    jobs.retry(cancelled.key, cancelled)
                    val second = withTimeout(5_000) { jobs.entries.first { it.single().state == "running" }.single() }
                    jobs.cancel(first.key, first)
                    jobs.forget(cancelled.key, cancelled)
                    assertEquals("running", jobs.entries.value.single().state)
                    jobs.cancel(second.key, second)
                    jobs.retry(cancelled.key, cancelled)
                    assertEquals("cancelled", jobs.entries.value.single().state)
                    jobs.forget(cancelled.key, cancelled)
                    val visible = jobs.entries.value.single()
                    jobs.forget(cancelled.key, cancelled, deleteFiles = true)
                    assertSame(visible, jobs.entries.value.single())
                    jobs.forget(visible.key, visible)
                    assertTrue(store.queue().isEmpty())
                } finally {
                    jobs.stop()
                }
            }
        } finally {
            client.close()
        }
    }

    @Test fun batchOwnerAloneCanStopAnActiveItem() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val catalog = object : Catalog by client.catalog {
            override suspend fun fetch(query: Query, cursor: String?) = Page(listOf(work))
        }
        val requests = InterruptedImage()
        try {
            DesktopLibrary(root, 555L).use { db ->
                val jobs = DesktopQueue(db.owner, db, db, catalog, client.books, requests, root, { true }) { true }
                try {
                    jobs.start()
                    jobs.startBatch(author, options.copy(includeManga = false))
                    withTimeout(5_000) { requests.started.await() }
                    val item = jobs.entries.value.single()
                    val row = item.downloadRow(jobs.batches.value)
                    assertFalse(row.canRetry || row.canCancel || row.canRemove)
                    jobs.cancel(item.key, item)
                    jobs.forget(item.key)
                    assertEquals("running", db.queue().single().state)
                    jobs.cancelBatch(requireNotNull(item.batchId))
                    val stopped = jobs.entries.value.single()
                    assertEquals("cancelled", stopped.state)
                    assertTrue(stopped.downloadRow(jobs.batches.value).canRetry)
                } finally {
                    jobs.stop()
                }
            }
        } finally {
            client.close()
        }
    }

    @Test fun cancelIsDurableAndRetryResumes() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val requests = InterruptedImage()
        DesktopLibrary(root, 555L).use { store ->
            val jobs = DesktopQueue(store.owner, store, store, client.catalog, client.books, requests, root) { true }
            jobs.start()
            jobs.enqueue(work, "original")
            withTimeout(5_000) { requests.started.await() }
            val original = jobs.entries.value.single()
            val key = original.key
            assertEquals(3f / 8, jobs.progress(key)?.value)
            jobs.cancel(key, original)
            assertEquals("cancelled", store.queue().single().state)
            assertEquals(3f / 8, store.queue().single().progress)
            requests.resume = true
            jobs.retry(key)
            withTimeout(5_000) { jobs.entries.first { it.singleOrNull()?.state == "done" } }
            assertEquals(3L, requests.offset)
            jobs.stop()
        }
        client.close()
    }

    @Test fun coldPreviewReadsOffTheCallerAndMemoryHitsWaitForClearAndCheckTheSession() = runBlocking {
        val bytes = renderIcon(32).use { image -> requireNotNull(image.encodeToData()).use { it.bytes } }
        val calls = AtomicInteger()
        val owner = AtomicInteger(1)
        val caller = Thread.currentThread()
        val reader = CompletableDeferred<Thread>()
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int): ByteArray {
                reader.complete(Thread.currentThread())
                calls.incrementAndGet()
                return bytes
            }
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) =
                error("Unexpected download")
        }
        DesktopLibrary(folder.root.toPath(), 75L).use { db ->
            val loader = DesktopArtwork(media, previews = db.previews) { owner.get().takeIf { it > 0 } }
            val url = DownloadSamples.preview
            val images = List(12) { async { loader.load(url) } }.awaitAll()
            assertEquals(1, calls.get())
            images.forEach { assertSame(images.first(), it) }
            val entered = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            val clear = async {
                db.previews.requests.clear {
                    entered.complete(Unit)
                    resume.await()
                }
            }
            entered.await()
            val stale = async(start = CoroutineStart.UNDISPATCHED) { loader.load(url) }
            try {
                assertFalse(stale.isCompleted)
                owner.incrementAndGet()
            } finally {
                resume.complete(Unit)
            }
            clear.await()
            assertTrue(runCatching { stale.await() }.exceptionOrNull() is CancellationException)
            owner.set(0)
            assertTrue(runCatching { loader.load(url) }.exceptionOrNull() is CancellationException)
            assertEquals(1, calls.get())
            assertNotSame(caller, reader.await())
        }
    }

    @Test fun clearingImagesCancelsOldLoadsAndCannotRefillAPreview() = runBlocking {
        val root = folder.root.toPath()
        val entered = CompletableDeferred<Unit>()
        val cancelled = CompletableDeferred<Unit>()
        val calls = AtomicInteger()
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int): ByteArray {
                if (calls.incrementAndGet() == 1) {
                    entered.complete(Unit)
                    try {
                        awaitCancellation()
                    } finally {
                        cancelled.complete(Unit)
                    }
                }
                return renderIcon(32).use { image -> requireNotNull(image.encodeToData()).use { it.bytes } }
            }

            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) =
                error("Unexpected download")
        }
        DesktopLibrary(root, 75L).use { db ->
            val artwork = DesktopArtwork(media, previews = db.previews)
            val old = async { artwork.load(DownloadSamples.preview) }
            try {
                withTimeout(5_000) { entered.await() }
                withTimeout(5_000) { db.clearCache() }
                assertTrue(cancelled.isCompleted)
                assertTrue(old.isCancelled)
                assertNull(db.previews.read(DownloadSamples.preview))
                repeat(2) { assertEquals(32, artwork.load(DownloadSamples.preview).width) }
                assertNotNull(db.previews.read(DownloadSamples.preview))
                assertEquals(2, calls.get())
                val signed = DownloadSamples.preview + "?sample=1"
                repeat(2) { artwork.load(signed) }
                assertEquals(4, calls.get())
                assertNull(db.previews.read(signed))
            } finally {
                old.cancelAndJoin()
            }
        }
    }

    @Test fun previewCacheReopensOfflineOnlyForTheSameAccountAndRecoversFromBadBytes() = runBlocking {
        val root = folder.root.toPath()
        val url = "https://i.pximg.net/c/360x360_70/img-master/img/2026/12/01/00/00/00/10_p0_square1200.jpg"
        var requests = 0
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int): ByteArray {
                requests++
                return renderIcon(32).use { image -> requireNotNull(image.encodeToData()).use { it.bytes } }
            }
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) =
                error("Unexpected download")
        }
        for (owner in listOf(1L, 1L, 2L)) DesktopLibrary(root, owner).use { db ->
            assertEquals(32, DesktopArtwork(media, previews = db.previews).load(url).width)
            assertEquals(owner.toInt(), requests)
        }
        DesktopLibrary(root, 1).use { db ->
            db.previews.write(url, byteArrayOf(1), db.previews.generation)
            val artwork = DesktopArtwork(media, previews = db.previews)
            assertEquals(32, artwork.load(url).width)
            assertEquals(3, requests)
            db.clearCache()
            assertEquals(32, artwork.load(url).width)
            assertEquals(4, requests)
        }
    }

    @Test fun offlineGapsAndSinglePageKeepTheOriginalFileSlot() {
        val book = work.copy(kind = Kind.MANGA, pageCount = 5)
        val key = DownloadKey("illust", book.id, "original")
        val item = Download(key, book, 555, "done", 1f, listOf("", "b", "", "d", ""))
        val pages = item.imagePages()
        assertTrue(pages.partial)
        assertEquals(listOf(2, 4), pages.numbers)
        assertEquals(3, pages.slot(pages.restore(3)))
        assertEquals(1, pages.slot(pages.restore(1)))
        assertEquals(3, pages.slot(pages.restore(8)))
        assertNull(pages.slot(-1))
        assertTrue(item.copy(files = listOf("")).imagePages().missing)
        assertTrue(item.copy(state = "running").imagePages().missing)
        val single = item.copy(key = key.copy(scope = "3"), files = listOf("d")).imagePages()
        assertEquals(4, single.number(0))
        assertEquals(0, single.slot(0))
        assertFalse(single.partial)
    }

    @Test fun downloadedPagesUseOnlyTheirAccountQueueWithoutNetworkFallback() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int) = error("Network disabled")
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
                val pixels = if (url.endsWith("first.png")) 64 else 128
                val bytes = renderIcon(pixels).use { image -> requireNotNull(image.encodeToData()).use { it.bytes } }
                write(bytes, bytes.size, bytes.size.toLong(), false)
            }
        }
        val book = work.copy(kind = Kind.MANGA, pageCount = 2,
            originals = listOf("https://i.pximg.net/first.png", "https://i.pximg.net/second.png"))
        val key = DownloadKey("illust", book.id, "original")
        fun queue(db: DesktopLibrary) = DesktopQueue(db.owner, db, db, client.catalog, client.books, media, root) { true }
        DesktopLibrary(root, 555).use { db ->
            val jobs = queue(db)
            jobs.start()
            jobs.enqueue(book, "original")
            val done = withTimeout(5_000) { jobs.entries.first { it.singleOrNull()?.state == "done" }.single() }
            assertEquals(2, done.files.size)
            db.savePosition(book.id, key.imageSource, 1, book.title)
            jobs.stop()
        }
        val second = DownloadPage(key, 1)
        DesktopLibrary(root, 555).use { db ->
            val jobs = queue(db)
            jobs.start()
            val loader = DesktopArtwork(media, jobs)
            assertEquals(1, db.position(book.id, key.imageSource))
            assertEquals(64, loader.load(DownloadPage(key, 0)).width)
            assertEquals(128, loader.load(second).width)
            assertTrue(runCatching { loader.load(second.copy(owner = 666)) }.isFailure)
            assertTrue(runCatching { loader.load(second.copy(index = -1)) }.isFailure)
            val inactive = DesktopArtwork(media, jobs) { null }
            assertTrue(runCatching { inactive.load(second) }.isFailure)
            val local = jobs.entries.value.single().files.last()
            assertTrue(runCatching { loader.load(local) }.isFailure)
            assertTrue(runCatching { loader.load(DownloadPage(key, 2)) }.isFailure)
            jobs.forget(key)
            assertTrue(runCatching { loader.load(second) }.isFailure)
            assertTrue(Files.isRegularFile(Path.of(local)))
            jobs.stop()
        }
        DesktopLibrary(root, 666).use { db ->
            val jobs = queue(db)
            jobs.start()
            assertTrue(runCatching { DesktopArtwork(media, jobs).load(second) }.isFailure)
            assertEquals(0, db.position(book.id, key.imageSource))
            jobs.stop()
        }
        client.close()
    }

    @Test fun singlePageAndFullDownloadHaveIndependentFilesAndProgress() = runBlocking {
        val root = folder.root.toPath()
        val other = Files.writeString(root.resolve(".pixiv-555-41-original-0.part"), "user-owned")
        val client = DesktopNetwork(root) {}.connection.value
        val both = CompletableDeferred<Unit>()
        val gate = CompletableDeferred<Unit>()
        val entered = AtomicInteger()
        val firstChunks = AtomicInteger()
        val requests = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int) = error("Streaming only")

            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
                assertEquals(0L, offset)
                val id = entered.incrementAndGet()
                val bytes = id.toString().repeat(4).toByteArray()
                write(bytes, 2, 4, false)
                // 后进入的请求可能先写完，要等两个首块都上报进度。
                if (firstChunks.incrementAndGet() == 2) both.complete(Unit)
                gate.await()
                write(bytes, 2, 4, false)
            }
        }
        DesktopLibrary(root, 555L).use { store ->
            store.save(Preferences(authorFolders = false, fileTemplate = "NUL"))
            val jobs = DesktopQueue(store.owner, store, store, client.catalog, client.books, requests, root) { true }
            jobs.start()
            jobs.enqueue(work, "original", "0")
            jobs.enqueue(work, "original")
            withTimeout(5_000) { both.await() }
            val pending = jobs.entries.value
            assertEquals(2, pending.mapNotNull { it.staging }.distinct().size)
            assertTrue(pending.all { jobs.progress(it.key)?.value == 0.5f })
            assertNotSame(jobs.progress(pending[0].key), jobs.progress(pending[1].key))
            gate.complete(Unit)
            val done = withTimeout(5_000) { jobs.entries.first { rows -> rows.all { it.state == "done" } } }
            assertTrue(done.all { jobs.progress(it.key) == null })
            val files = done.map { Path.of(it.files.single()) }
            assertEquals(setOf("1111", "2222"), files.map(Files::readString).toSet())
            assertTrue(files.all { it.fileName.toString().startsWith("_NUL") })
            assertEquals("user-owned", Files.readString(other))
            assertTrue(pending.none { Files.exists(Path.of(it.staging!!)) })
            jobs.stop()
        }
        client.close()
    }

    private fun withSavedFiles(test: suspend (DesktopLibrary, DesktopQueue) -> Unit) = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val books = object : BookSource {
            override suspend fun read(id: Long, source: String, conversion: Int) =
                Book("Title", "Author", MarkdownNovelParser.parse("Body"))
        }
        try {
            DesktopLibrary(root, 555L).use { store ->
                val media = InterruptedImage().apply { resume = true }
                val jobs = DesktopQueue(store.owner, store, store, client.catalog, books, media, root) { true }
                try {
                    jobs.start()
                    test(store, jobs)
                } finally {
                    jobs.stop()
                }
            }
        } finally {
            client.close()
        }
    }

    private suspend fun DesktopQueue.saved(item: Work = work, format: String = "original"): Download {
        enqueue(item, format)
        return withTimeout(5000) {
            entries.first { rows -> rows.any { it.key.id == item.id && it.state == "done" } }
                .single { it.key.id == item.id }
        }
    }

    @Test fun existingAuthorDirectoryIsRecheckedAfterEachPublication() = withSavedFiles { store, jobs ->
        val output = folder.newFolder("output").toPath().toRealPath()
        store.save(Preferences(outputFolder = output.toString(), authorFolders = true))
        val author = Files.createDirectory(output.resolve("artist_37"))
        val first = jobs.saved()
        assertEquals(author, Path.of(first.files.single()).parent)
        val original = Files.move(author, output.resolve("renamed"))
        Files.writeString(author, "keep")
        val next = work.copy(id = 42)
        jobs.enqueue(next, "original")
        val failed = withTimeout(5000) {
            jobs.entries.first { rows -> rows.any { it.key.id == next.id && it.state == "failed" } }
                .single { it.key.id == next.id }
        }
        assertEquals("keep", Files.readString(author))
        assertTrue(failed.files.isEmpty())
        Files.delete(author)
        Files.move(original, author)
        jobs.retry(failed.key, failed)
        val done = withTimeout(5000) {
            jobs.entries.first { rows -> rows.any { it.key.id == next.id && it.state == "done" } }
        }
        assertEquals(listOf(next.id, work.id), done.map { it.key.id })
        assertEquals(author, Path.of(done.first().files.single()).parent)
        assertEquals("12345678", Files.readString(Path.of(first.files.single())))
    }

    @Test fun checkedDeletionSurvivesRestartAndProtectsBothAccounts() {
        withSavedFiles { store, jobs ->
            val row = jobs.saved(work.copy(pageCount = 3, originals = listOf("a.jpg", "b.jpg", "c.jpg")))
            val other = work.copy(id = 88)
            store.put(row.copy(key = row.key.copy(id = other.id), work = other, files = row.files.take(1)))
            DesktopLibrary(folder.root.toPath(), 666L).use { second ->
                second.put(row.copy(owner = second.owner, files = listOf(row.files[1])))
            }
        }
        withSavedFiles { store, jobs ->
            val row = jobs.entries.value.single { it.key.id == work.id }
            jobs.forget(row.key, row, deleteFiles = true)
            assertEquals(88L, store.queue().single().key.id)
            assertEquals(listOf(true, true, false), row.files.map { Files.exists(Path.of(it)) })
        }
    }

    @Test fun checkedDeletionKeepsChangedFileAndRetriesAfterPartialFailure() = withSavedFiles { store, jobs ->
        val row = jobs.saved(work.copy(pageCount = 2, originals = listOf("a.jpg", "b.jpg")))
        val changed = Files.writeString(Path.of(row.files.last()), "87654321")
        assertTrue(runCatching { jobs.forget(row.key, row, true) }.isFailure)
        assertFalse(Files.exists(Path.of(row.files.first())))
        assertEquals("87654321", Files.readString(changed))
        assertSame(row, jobs.entries.value.single())
        assertEquals(row.key, store.queue().single().key)
        Files.delete(changed)
        jobs.forget(row.key, row, true)
        assertTrue(store.queue().isEmpty())
    }

    @Test fun checkedDeletionSkipsMissingFileAndRemovesRecord() = withSavedFiles { store, jobs ->
        val row = jobs.saved(work.copy(pageCount = 2, originals = listOf("a.jpg", "b.jpg")))
        Files.delete(Path.of(row.files.first()))
        jobs.forget(row.key, row, deleteFiles = true)
        assertTrue(store.queue().isEmpty())
        assertTrue(jobs.entries.value.isEmpty())
        assertFalse(Files.exists(Path.of(row.files.last())))
    }

    @Test fun bookDeletionRequiresOptInAndPublicationProof() = withSavedFiles { store, jobs ->
        val book = work.copy(kind = Kind.NOVEL)
        val first = jobs.saved(book, "pixiv")
        jobs.forget(first.key, first)
        val original = Path.of(first.files.single())
        assertTrue(Files.exists(original))
        val second = jobs.saved(book, "pixiv")
        jobs.forget(second.key, second, true)
        assertFalse(Files.exists(Path.of(second.files.single())))
        store.put(first)
        assertTrue(runCatching { store.removeSaved(first, {}) { true } }.isFailure)
        assertTrue(Files.exists(original))
        assertEquals(first.key, store.queue().single().key)
    }

    @Test fun legacyTextRequiresConfirmationAndRechecksFileBeforeDeleting() {
        withSavedFiles { store, jobs ->
            val row = jobs.saved(work.copy(kind = Kind.NOVEL, title = "旧版中文小说"), "txt")
            jobs.forget(row.key, row)
            store.put(row)
        }
        withSavedFiles { store, jobs ->
            val row = jobs.entries.value.single()
            val file = Path.of(row.files.single())
            val review = requireNotNull(jobs.forget(row.key, row, true))
            assertEquals(row.files, review.paths)
            assertTrue(Files.exists(file))
            assertEquals(row, store.queue().single())
            Files.writeString(file, "用户在确认之前替换了文件")
            assertTrue(runCatching { review.confirm() }.isFailure)
            assertEquals("用户在确认之前替换了文件", Files.readString(file))
            assertSame(row, jobs.entries.value.single())
            requireNotNull(jobs.forget(row.key, row, true)).confirm()
            assertFalse(Files.exists(file))
            assertTrue(store.queue().isEmpty())
            assertTrue(jobs.entries.value.isEmpty())
        }
    }

    @Test fun legacyImageReviewRechecksOtherAccountReferences() {
        withSavedFiles { store, jobs ->
            val row = jobs.saved(work.copy(pageCount = 2, originals = listOf("a.jpg", "b.jpg")))
            jobs.forget(row.key, row)
            store.put(row)
        }
        withSavedFiles { store, jobs ->
            val row = jobs.entries.value.single()
            val review = requireNotNull(jobs.forget(row.key, row, true))
            assertEquals(row.files, review.paths)
            DesktopLibrary(folder.root.toPath(), 666L).use { other ->
                other.put(row.copy(owner = other.owner, files = row.files.take(1)))
            }
            review.confirm()
            assertTrue(Files.exists(Path.of(row.files.first())))
            assertFalse(Files.exists(Path.of(row.files.last())))
            assertTrue(store.queue().isEmpty())
        }
    }

    @Test fun legacyRecordCannotOfferUnrelatedFileForDeletion() {
        val unrelated = folder.newFile("personal.txt").apply { writeText("保留") }
        withSavedFiles { store, _ ->
            val book = work.copy(kind = Kind.NOVEL)
            store.put(Download(DownloadKey("novel", book.id, "txt"), book, store.owner, "done", 1f,
                files = listOf(unrelated.absolutePath)))
        }
        withSavedFiles { store, jobs ->
            val row = jobs.entries.value.single()
            assertTrue(runCatching { jobs.forget(row.key, row, true) }.isFailure)
            assertEquals(row, store.queue().single())
            jobs.forget(row.key, row)
            assertTrue(store.queue().isEmpty())
            assertEquals("保留", unrelated.readText())
        }
    }

    @Test fun legacyConfirmationCannotRemoveAnotherDownloadWithTheSameKey() {
        withSavedFiles { store, jobs ->
            val row = jobs.saved(work.copy(kind = Kind.NOVEL), "txt")
            jobs.forget(row.key, row)
            store.put(row)
        }
        withSavedFiles { store, jobs ->
            val old = jobs.entries.value.single()
            val review = requireNotNull(jobs.forget(old.key, old, true))
            jobs.forget(old.key, old)
            val replacement = jobs.saved(old.work, "txt")
            review.confirm()
            assertSame(replacement, jobs.entries.value.single())
            assertEquals(replacement.files, store.queue().single().files)
            assertTrue(Files.exists(Path.of(old.files.single())))
            assertTrue(Files.exists(Path.of(replacement.files.single())))
        }
    }

    @Test fun otherAccountHardLinkAndStaleDatabaseRowsBlockDeletion() = withSavedFiles { store, jobs ->
        val row = jobs.saved()
        val file = Path.of(row.files.single())
        val alias = Files.createLink(file.resolveSibling("alias"), file)
        DesktopLibrary(folder.root.toPath(), 666L).use { other ->
            other.put(row.copy(owner = other.owner, files = listOf(alias.toString())))
        }
        store.put(row.copy(files = listOf(alias.toString())))
        assertTrue(runCatching { jobs.forget(row.key, row, true) }.isFailure)
        assertTrue(Files.exists(file))
        assertEquals(alias.toString(), store.queue().single().files.single())
        store.put(row)
        jobs.forget(row.key, row, true)
        assertTrue(store.queue().isEmpty())
        assertTrue(Files.isSameFile(file, alias))
    }

    @Test fun deniedDeletionKeepsFilesAndRecord() = withSavedFiles { store, jobs ->
        val row = jobs.saved()
        val file = Path.of(row.files.single())
        if (System.getProperty("os.name").startsWith("Windows")) {
            Files.setAttribute(file, "dos:readonly", true)
            try {
                assertTrue(runCatching { jobs.forget(row.key, row, true) }.isFailure)
            } finally {
                Files.setAttribute(file, "dos:readonly", false)
            }
        } else {
            val backup = Files.move(file, file.resolveSibling("backup"))
            Files.createSymbolicLink(file, backup)
            assertTrue(runCatching { jobs.forget(row.key, row, true) }.isFailure)
            Files.delete(file)
            Files.move(backup, file)
        }
        assertEquals(row.key, store.queue().single().key)
        jobs.forget(row.key, row, true)
        assertFalse(Files.exists(file))
    }

    @Test fun forgetRemovesOnlyOwnedPartFiles() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val requests = InterruptedImage()
        DesktopLibrary(root, 555L).use { store ->
            val jobs = DesktopQueue(store.owner, store, store, client.catalog, client.books, requests, root) { true }
            jobs.start()
            jobs.enqueue(work, "original")
            withTimeout(5_000) { requests.started.await() }
            val running = jobs.entries.value.single()
            val path = Path.of(running.staging!!)
            val unrelated = Files.writeString(path.resolve("notes.txt"), "keep")
            jobs.forget(running.key)
            assertTrue(jobs.entries.value.isEmpty())
            assertTrue(store.queue().isEmpty())
            assertFalse(Files.exists(path.resolve("image-0.part")))
            assertEquals("keep", Files.readString(unrelated))
            jobs.stop()
        }
        client.close()
    }

    @Test fun changingProxyDuringSeriesKeepsCompletedChaptersButDropsLateText() = runBlocking {
        val root = folder.root.toPath()
        val network = DesktopNetwork(root) {}
        val sources = network.sources
        val seen = mutableListOf<Long>()
        val remote = object : BookSource {
            override suspend fun read(id: Long, source: String, conversion: Int): Book {
                seen += id
                val body = if (id == 202L && seen.size == 2) {
                    network.applyNetwork(Preferences(proxyHost = "localhost", proxyPort = 1010))
                    "late"
                } else "chapter-$id"
                return Book("fixture", "author", MarkdownNovelParser.parse(body))
            }
        }
        val entry = work.copy(kind = Kind.NOVEL, seriesId = 99)
        val chapters = listOf(Chapter(101, "one", 1), Chapter(202, "two", 2))
        DesktopLibrary(root, 11).use { db ->
            val queue = DesktopQueue(db.owner, db, db, sources.catalog, remote, sources.media, root,
                connectionVersion = { sources.connection.version }) { true }
            try {
                queue.start()
                queue.enqueueSeries(entry, "txt", chapters, true)
                val result = withTimeout(5_000) { queue.entries.first { it.single().state == "done" }.single() }
                val text = Files.readString(Path.of(result.files.single()))
                assertEquals(listOf(101L, 202L, 202L), seen)
                assertTrue("chapter-101" in text && "chapter-202" in text)
                assertFalse("late" in text)
            } finally {
                queue.stop()
                network.connection.value.close()
            }
        }
    }

    @Test fun seriesRestartsFromTheInterruptedChapterWithSeparateSelections() = runBlocking {
        val root = folder.root.toPath()
        val connection = DesktopNetwork(root) {}.connection.value
        val seen = java.util.concurrent.CopyOnWriteArrayList<Long>()
        val part = CompletableDeferred<Unit>()
        var online = false
        val source = object : BookSource {
            override suspend fun read(id: Long, source: String, conversion: Int): Book {
                seen.add(id)
                if (id == 202L && !online) {
                    part.complete(Unit)
                    awaitCancellation()
                }
                return Book("Chapter $id", "Studio", MarkdownNovelParser.parse("Body $id"))
            }
        }
        val entry = work.copy(kind = Kind.NOVEL, seriesId = 99, seriesTitle = "Book")
        val chapters = listOf(Chapter(202, "Chapter two", 2), Chapter(101, "Chapter one", 1))
        fun queue(db: DesktopLibrary) =
            DesktopQueue(db.owner, db, db, connection.catalog, source, connection.media, root) { true }
        DesktopLibrary(root, 321).use { db ->
            db.save(Preferences(seriesFileTemplate = "series-{series}-{id}"))
            val jobs = queue(db)
            jobs.start()
            jobs.enqueueSeries(entry, "pixiv", chapters, true)
            withTimeout(5000) { part.await() }
            jobs.stop()
            val saved = db.queue().single()
            assertTrue(Files.size(Path.of(saved.staging!!).resolve("chapter-101.part")) > 0)
            assertEquals(DownloadKey("series", 99, "pixiv"), saved.key)
        }
        online = true
        DesktopLibrary(root, 321).use { db ->
            val jobs = queue(db)
            jobs.start()
            val done = withTimeout(5000) { jobs.entries.first { it.singleOrNull()?.state == "done" }.single() }
            assertEquals(listOf(101L, 202L, 202L), seen.toList())
            assertEquals("series-Book-99.pixiv", Path.of(done.files.single()).fileName.toString())
            val document = connection.books.read(99, done.files.single()).document
            assertTrue(document.fullText.indexOf("Body 101") < document.fullText.indexOf("Body 202"))
            jobs.enqueueSeries(entry, "pixiv", chapters.take(1), false)
            jobs.enqueueSeries(entry, "pixiv", chapters.takeLast(1), false)
            val results = withTimeout(5000) { jobs.entries.first { rows -> rows.size == 3 && rows.all { it.state == "done" } } }
            assertEquals(setOf("", "chapters:101", "chapters:202"), results.map { it.key.scope }.toSet())
            assertEquals(3, results.map { it.files.single() }.distinct().size)
            jobs.stop()
            for ((index, item) in results.withIndex()) {
                val path = item.files.single()
                val text = connection.books.read(0, path).document.fullText
                assertEquals(item.key.scope != "chapters:202", text.contains("Body 101"))
                assertEquals(item.key.scope != "chapters:101", text.contains("Body 202"))
                db.savePosition(item.key.id, path, index + 1, item.work.title)
            }
            assertEquals(3, db.recentReading().size)
            for ((index, item) in results.withIndex()) {
                assertEquals(index + 1, db.position(0, item.files.single()))
            }
            db.removePosition(0, done.files.single())
            assertEquals(results.filter { it.key.scope.isNotEmpty() }.map { it.files.single() }.toSet(),
                db.recentReading().map { it.sourceKey }.toSet())
        }
        connection.close()
    }

    @Test fun reopensLocalDocumentsAndRejectsUnsupportedFiles() = runBlocking {
        val root = folder.root.toPath()
        val client = DesktopNetwork(root) {}.connection.value
        val books = client.books
        val local = Files.writeString(root.resolve("story.md"), "# 第一章\n\n森林里的风。")
        assertTrue(books.read(0L, local.toString()).document.fullText.contains("森林里的风"))
        val text = Files.writeString(root.resolve("story.txt"), "春天到了。")
        assertTrue(books.read(0L, text.toString()).document.fullText.contains("春天到了"))
        val unknown = Files.writeString(root.resolve("book.exe"), "fixture")
        assertTrue(runCatching { books.read(0L, unknown.toString()) }.isFailure)
        client.close()
    }
}
