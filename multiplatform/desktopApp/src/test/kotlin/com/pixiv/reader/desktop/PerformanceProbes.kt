package com.pixiv.reader.desktop

import com.pixiv.reader.core.common.media.FramePlayback
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.common.model.UserBatchOptions
import com.pixiv.reader.desktop.PerformanceSamples.COVER
import com.pixiv.reader.desktop.PerformanceSamples.OWNER
import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.download.DesktopQueue
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.shared.*
import java.lang.reflect.Proxy
import java.nio.file.Files
import java.nio.file.Path
import java.sql.Connection
import java.sql.DriverManager
import java.util.concurrent.atomic.AtomicInteger
import kotlin.system.measureNanoTime
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

private fun connection(owner: Any) =
    owner.javaClass.getDeclaredField("db").apply { isAccessible = true }.get(owner) as Connection

internal suspend fun previewHits(root: Path, assets: Path, pass: Int): Map<String, Number> {
    val picture = Files.readAllBytes(assets.resolve("1.jpg"))
    val commits = AtomicInteger()
    val times = LongArray(100)
    val stats = mutableMapOf<String, Number>()
    val db = DesktopLibrary(root, OWNER)
    val start: Long
    db.use {
        // 监听 SQLite 提交，包括自动提交和关闭时的回写。校验使用另一条连接。
        val sql = connection(db.previews)
        val listener = Class.forName("org.sqlite.SQLiteCommitListener")
        val callback = Proxy.newProxyInstance(listener.classLoader, arrayOf(listener)) { proxy, method, args ->
            when (method.name) {
                "hashCode" -> System.identityHashCode(proxy)
                "equals" -> proxy === args[0]
                "onCommit" -> commits.incrementAndGet()
                else -> null
            }
        }
        sql.javaClass.getMethod("addCommitListener", listener).invoke(sql, callback)
        start = System.nanoTime()
        for (i in times.indices) {
            val url = "${COVER}seed${pass * times.size + i + 1}.jpg"
            val hit: ByteArray?
            times[i] = measureNanoTime { hit = db.previews.read(url) }
            check(picture.contentEquals(hit))
        }
        stats["readMs"] = times.sum() / 1e6
        stats["readCommits"] = commits.get()
    }
    stats["throughCloseMs"] = (System.nanoTime() - start) / 1e6
    stats["totalCommits"] = commits.get()
    times.sort()
    stats["p95Ms"] = times[94] / 1e6
    stats["hits"] = times.size
    stats["bytes"] = picture.size
    DriverManager.getConnection("jdbc:sqlite:${root.resolve("accounts/$OWNER/previews.db")}").use { checkDb ->
        checkDb.createStatement().use { statement ->
            statement.executeQuery("SELECT count(*),sum(used>1000) FROM preview").use {
                check(it.next() && it.getInt(1) == 1000 && it.getInt(2) == (pass + 1) * times.size)
            }
        }
    }
    return stats
}

internal suspend fun authorBatch(
    root: Path, assets: Path, db: DesktopLibrary, size: Int, pass: Int,
): Map<String, Number> {
    val picture = Files.readAllBytes(assets.resolve("1.jpg"))
    val sample = PerformanceSamples.gallery.first()
    val works = List(size) {
        val id = 1000L + size * pass + it
        sample.copy(id = id, title = "星空与海 $id", cover = "$COVER$id.jpg",
            originals = listOf("https://i.pximg.net/img-original/$id.jpg"))
    }
    val sql = connection(db)
    // 触发器只在临时连接上记录实际入库的批次字节数，不含作品下载表和 SQLite 日志。
    sql.createStatement().use { statement ->
        statement.execute("CREATE TEMP TABLE IF NOT EXISTS sizes(n INTEGER)")
        statement.execute("DELETE FROM sizes")
        for (action in listOf("INSERT", "UPDATE")) {
            statement.execute("""CREATE TEMP TRIGGER IF NOT EXISTS count_$action AFTER $action ON config
                WHEN NEW.name LIKE 'author-batch:%' BEGIN
                INSERT INTO sizes VALUES(length(CAST(NEW.payload AS BLOB))); END""")
        }
    }
    val network = DesktopNetwork(root) { error("Offline") }
    val catalog = object : Catalog by network.sources.catalog {
        override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
            val offset = cursor?.toInt() ?: 0
            val end = minOf(offset + 30, size)
            return Page(works.subList(offset, end), end.takeIf { it < size }?.toString())
        }
    }
    val media = object : MediaSource by OfflineMedia(assets) {
        override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
            check(offset == 0L)
            write(picture, picture.size, picture.size.toLong(), false)
        }
    }
    val queue = DesktopQueue(OWNER, db, db, catalog, OfflineMedia(assets), media, root.resolve("out")) { true }
    try {
        queue.start()
        val elapsed = measureNanoTime {
            queue.startBatch(AuthorInfo(sample.creator.id, sample.creator.name, null, null, null),
                UserBatchOptions(true, false, false, "EPUB", size, true, true, false))
            val done = queue.batches.first { !it.single().isActive }.single()
            check(done.status == BatchStage.DONE && done.completedCount == size) { done }
        }
        val batch = db.batches().single()
        check(batch.remaining.isEmpty() && batch.failed.isEmpty() && batch.progress.completedCount == size)
        val files = db.queue().filter { it.batchId == batch.progress.id }
        check(files.map { it.key.id }.sorted() == works.map { it.id })
        for (row in files) {
            check(row.state == "done" && Files.readAllBytes(Path.of(row.files.single())).contentEquals(picture))
        }
        val result = sql.createStatement().use { statement ->
            statement.executeQuery("SELECT count(*),sum(n) FROM sizes").use {
                check(it.next() && it.getInt(1) > 0)
                mapOf("writes" to it.getInt(1), "jsonBytes" to it.getLong(2), "batchMs" to elapsed / 1e6)
            }
        }
        queue.dismissBatch(batch.progress.id)
        return result
    } finally {
        queue.stop()
        network.connection.value.close()
    }
}

internal suspend fun playbackLoop(assets: Path): Map<String, Number> = coroutineScope {
    val frames = DesktopArtwork(OfflineMedia(assets)).animation(PerformanceSamples.animation)
    var decoded = 0
    var shown = 0
    var bytes = 0L
    try {
        val playback = FramePlayback(frames.count, frames::duration)
        val elapsed = measureNanoTime {
            launch {
                playback.play(true, { index ->
                    frames.frame(index).also {
                        check(it.width == 960 && it.height == 540)
                        decoded++
                        bytes += frames.byteSize(it)
                    } to index
                }, frames.budget, { frames.byteSize(it.first) }) { (_, index) ->
                    check(index == shown % frames.count && frames.duration(index) == 40)
                    if (++shown == frames.count * 3) cancel()
                }
            }.join()
        }
        check(shown == 72)
        mapOf("decoded" to decoded, "shown" to shown, "pixelBytes" to bytes, "playMs" to elapsed / 1e6)
    } finally {
        frames.close()
    }
}
