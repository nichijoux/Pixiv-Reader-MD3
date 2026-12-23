package com.pixiv.reader.desktop

import com.pixiv.reader.desktop.network.DesktopNetwork
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ArtworkTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun appIconFromAndroidArtwork() {
        renderIcon(128).use { image ->
            assertEquals(128, image.height)
            assertTrue(requireNotNull(image.encodeToData()).size > 1000)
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
