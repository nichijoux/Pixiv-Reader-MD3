package com.pixiv.reader.desktop

import com.pixiv.reader.desktop.network.DesktopNetwork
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
