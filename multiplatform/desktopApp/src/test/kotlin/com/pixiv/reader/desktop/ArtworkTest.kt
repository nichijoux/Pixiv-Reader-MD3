package com.pixiv.reader.desktop

import com.pixiv.reader.core.common.download.ImageActions
import com.pixiv.reader.desktop.data.DesktopLibrary
import com.pixiv.reader.desktop.network.DesktopNetwork
import com.pixiv.reader.shared.AnimationFrame
import com.pixiv.reader.shared.AnimationInfo
import com.pixiv.reader.shared.MediaSource
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.imageio.ImageIO

class ArtworkTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun wallpaperReportsDecodeFailuresButPreservesCancellationAndFatalErrors() = runBlocking {
        suspend fun report(cause: Throwable): Throwable? {
            var reported: Throwable? = null
            coroutineScope {
                val actions = ImageActions<Unit>(
                    this, { true }, submit = { _, _, _ -> error("意外下载") },
                    queued = { _, _ -> error("意外入队") }, failed = { throw it },
                )
                actions.wallpaper(
                    "fixture", apply = { _, _ -> throw cause },
                    success = { error("意外成功") }, failure = { reported = it },
                )
            }
            return reported
        }

        val memory = OutOfMemoryError("解码失败")
        val failure = IllegalStateException("设置失败")
        val fatal = AssertionError("断言失败")
        assertSame(memory, report(memory))
        assertSame(failure, report(failure))
        assertNull(report(CancellationException()))
        // 调试模式下协程恢复栈帧会复制异常，原始对象保留在 cause 链末尾。
        val thrown = runCatching { report(fatal) }.exceptionOrNull()
        assertTrue(thrown is AssertionError)
        assertSame(fatal, generateSequence(thrown) { it.cause }.last())
    }

    @Test fun previewFromAnExpiredConnectionNeverReachesDiskOrMemory() = runBlocking {
        val image = renderIcon(16).use { requireNotNull(it.encodeToData()).use { data -> data.bytes } }
        val url = "https://i.pximg.net/img-master/late.png"
        var reads = 0
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int) = image.also { reads++ }
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) =
                error("意外的下载")
        }
        DesktopLibrary(folder.root.toPath(), 37).use { db ->
            val owner = Any()
            var expire = true
            val artwork = DesktopArtwork(media, previews = db.previews) {
                owner.takeUnless { expire && Thread.holdsLock(db.previews) }
            }
            assertTrue(runCatching { artwork.load(url) }.exceptionOrNull() is CancellationException)
            assertNull(db.previews.read(url))
            expire = false
            assertEquals(16, artwork.load(url).width)
            assertEquals(2, reads)
            assertArrayEquals(image, db.previews.read(url))
        }
    }

    @Test fun releasedAnimationCannotDecodeMoreFrames() = runBlocking {
        val image = renderIcon(64).use { requireNotNull(it.encodeToData()).use { data -> data.bytes } }
        val zip = ByteArrayOutputStream().apply {
            ZipOutputStream(this).use { it.putNextEntry(ZipEntry("frame.png")); it.write(image) }
        }.toByteArray()
        val media = object : MediaSource {
            override suspend fun read(url: String, maxBytes: Int) = zip
            override suspend fun stream(url: String, offset: Long, write: (ByteArray, Int, Long, Boolean) -> Unit) =
                error("Unexpected stream")
        }
        val frames = DesktopArtwork(media).animation(AnimationInfo("fixture", listOf(AnimationFrame("frame.png", 70))))
        assertEquals(64, frames.frame(0).width)
        assertEquals(70, frames.duration(0))
        frames.close()
        assertTrue(runCatching { frames.frame(0) }.isFailure)
    }

    @Test fun appIconFromAndroidArtwork() {
        renderIcon(128).use { image ->
            assertEquals(128, image.height)
            assertTrue(requireNotNull(image.encodeToData()).size > 1000)
        }
    }

    @Test fun distributionIconsDecodeAtAdvertisedSizes() {
        val root = folder.newFolder()
        DistributionIcon.main(arrayOf(root.absolutePath))
        val linux = ImageIO.read(root.resolve("pixiv.png"))
        assertEquals(512, linux.width)
        assertEquals(512, linux.height)

        val bytes = root.resolve("pixiv.ico").readBytes()
        val directory = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(1, directory.getShort(2).toInt())
        val sizes = listOf(16, 20, 24, 32, 40, 48, 64, 96, 128, 256)
        assertEquals(sizes.size, directory.getShort(4).toInt())
        sizes.forEachIndexed { index, size ->
            val entry = 6 + index * 16
            assertEquals(size.toByte(), directory[entry])
            assertEquals(size.toByte(), directory[entry + 1])
            val length = directory.getInt(entry + 8)
            val offset = directory.getInt(entry + 12)
            val image = ImageIO.read(ByteArrayInputStream(bytes, offset, length))
            assertEquals(size, image.width)
            assertEquals(size, image.height)
        }
    }

    @Test fun publicPixivPlaceholderThroughRealImageClient() = runBlocking {
        assumeTrue(java.lang.Boolean.getBoolean("liveImage"))
        val network = DesktopNetwork(folder.root.toPath()) { error("Unexpected login") }
        network.connection.value.use { connection ->
            val loader = DesktopArtwork(connection.media)
            val url = "https://s.pximg.net/common/images/no_profile.png"
            val image = loader.load(url)
            assertTrue(image.width > 0 && image.height > 0)
            assertSame(image, loader.load(url))
        }
    }
}
