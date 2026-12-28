package com.pixiv.reader.desktop

import com.pixiv.reader.app.TabletSceneData
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.parser.MarkdownNovelParser
import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.shared.*
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.sql.DriverManager
import java.util.Random
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.imageio.ImageIO
import kotlin.system.measureNanoTime
import kotlinx.coroutines.channels.Channel

/** 先在独立进程造样，图片生成、历史记录入库和文件复制都不计入应用启动。 */
internal object PerformanceSamples {
    const val OWNER = 37L
    const val SERIES_SIZE = 48
    const val CHUNKS = 48
    const val TRANSFER_CHUNKS = CHUNKS * 2 + 1
    const val COVER = "https://i.pximg.net/img-master/fixture/"
    const val ORIGINAL = "https://i.pximg.net/img-original/fixture.jpg"
    const val ILLUSTRATION = "https://i.pximg.net/img-original/chapter.jpg"
    val author = Creator(TabletSceneData.AUTHOR_ID, TabletSceneData.AUTHOR)
    val gallery = TabletSceneData.entries.map {
        Work(it.id, Kind.ILLUST, it.title, author, "$COVER${it.id}.jpg", TabletSceneData.ART_WIDTH, it.height,
            TabletSceneData.CAPTION, tags = TabletSceneData.tags)
    }
    val animation = AnimationInfo("fixture.zip", List(24) { AnimationFrame("$it.jpg", 40) })
    val chapters = (1L..SERIES_SIZE).map { Chapter(it, "第 $it 章", it.toInt()) }

    private fun jpeg(width: Int, height: Int, seed: Int, noise: Boolean = false): ByteArray {
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        val random = Random(seed.toLong())
        for (y in 0 until height) for (x in 0 until width) {
            val rgb = if (noise) random.nextInt() else
                ((x + 5 * seed and 255) shl 16) or ((y + 7 * seed and 255) shl 8) or ((x + y) / 3 and 255)
            image.setRGB(x, y, rgb)
        }
        return ByteArrayOutputStream().use { check(ImageIO.write(image, "jpg", it)); it.toByteArray() }
    }

    suspend fun prepare(root: Path, cases: List<String>) {
        ImageIO.setUseCache(false)
        for (item in gallery) Files.write(root.resolve("${item.id}.jpg"), jpeg(item.width, item.height, item.id.toInt()))
        Files.write(root.resolve("large.jpg"), jpeg(4096, 3072, 5, true))
        Files.write(root.resolve("chapter.jpg"), jpeg(1440, 1080, 7, true))
        ZipOutputStream(Files.newOutputStream(root.resolve(animation.zip))).use { zip ->
            // 故意逆序打包，检查播放使用元数据中的顺序。
            for ((index, frame) in animation.frames.withIndex().reversed()) {
                zip.putNextEntry(ZipEntry(frame.file).apply { time = 0 })
                zip.write(jpeg(960, 540, index))
                zip.closeEntry()
            }
        }
        for (size in listOf(0, 10, 100, 1000)) {
            if (size != 0 && "downloads-$size" !in cases) continue
            val base = root.resolve("history-$size")
            DesktopLibrary(base, OWNER).use { db ->
                DesktopConsent(base).accept()
                db.finishAppearance("light", "zh")
                db.save(db.preferences.value.copy(seenTours = setOf("main", "viewer")))
                for (id in 2L..size) {
                    val item = gallery.first().copy(id = id, title = "历史作品 $id", height = 1200, cover = null)
                    db.put(Download(DownloadKey("illust", id, "original"), item, OWNER, "done", 1f))
                }
                if (size == 0) db.previews.write(gallery.first().cover!!, byteArrayOf(1), db.previews.generation)
            }
        }
        val template = root.resolve("history-0/accounts/$OWNER/previews.db")
        val thumb = Files.readAllBytes(root.resolve("1.jpg"))
        val digest = MessageDigest.getInstance("SHA-256")
        for (label in listOf("100", "1000", "10000", "full")) {
            if ("cache-$label" !in cases && !(label == "10000" && "waterfall" in cases) &&
                !(label == "1000" && "hits" in cases)) continue
            val size = label.toIntOrNull() ?: 10_000
            val payload = if (label == "full") thumb.copyOf(256 * 1024 * 1024 / size) else thumb
            val file = Files.copy(template, root.resolve("preview-$label.db"))
            DriverManager.getConnection("jdbc:sqlite:$file").use { db ->
                db.autoCommit = false
                db.createStatement().use { it.executeUpdate("DELETE FROM preview") }
                db.prepareStatement("INSERT INTO preview VALUES(?,?,?)").use { insert ->
                    for (id in 1..size) {
                        insert.setBytes(1, digest.digest("${COVER}seed$id.jpg".toByteArray()))
                        insert.setBytes(2, payload)
                        insert.setInt(3, id)
                        insert.executeUpdate()
                    }
                }
                db.commit()
            }
        }
        Files.delete(template)
    }
}

internal class OfflineMedia(private val root: Path) : MediaSource, BookSource {
    val nextChunk = Channel<Unit>()
    val published = Channel<Long>()
    val misses = java.util.concurrent.atomic.AtomicInteger()

    override suspend fun read(url: String, maxBytes: Int): ByteArray {
        misses.incrementAndGet()
        val file = when (url) {
            PerformanceSamples.ORIGINAL -> "large.jpg"
            PerformanceSamples.ILLUSTRATION -> "chapter.jpg"
            PerformanceSamples.animation.zip -> url
            else -> PerformanceSamples.gallery.single { it.cover == url }.let { "${it.id}.jpg" }
        }
        return Files.readAllBytes(root.resolve(file)).also { check(it.size in 1..maxBytes) }
    }

    override suspend fun read(id: Long, source: String, conversion: Int): Book {
        val body = "chapter-$id\n" + ("清晨的海岸和灯塔。風の音を聞きながら歩いた。\n").repeat(400)
        val text = MarkdownNovelParser.parse(body)
        val image = NovelBlock.Image(PerformanceSamples.ILLUSTRATION)
        return Book("第 $id 章", "Sora", text.copy(blocks = text.blocks + image))
    }

    override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) {
        check(url == PerformanceSamples.ORIGINAL && offset == 0L)
        val bytes = ByteArray(8192)
        val total = PerformanceSamples.TRANSFER_CHUNKS.toLong() * bytes.size
        repeat(PerformanceSamples.TRANSFER_CHUNKS - 1) {
            nextChunk.receive()
            published.send(measureNanoTime { write(bytes, bytes.size, total, false) })
        }
        nextChunk.receive()
        write(bytes, bytes.size, total, false)
    }
}
