package com.pixiv.reader.desktop

import androidx.compose.ui.graphics.toComposeImageBitmap
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import javax.imageio.ImageIO

class TabletWallpaperTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun staleDecodedImageDoesNotReplaceTheActiveFile() = runBlocking {
        val directory = folder.newFolder("stale").toPath()
        val image = renderIcon(128).use { it.toComposeImageBitmap() }
        var applied = 0
        val wallpaper = DesktopWallpaper(directory, "png") { applied++ }
        assertTrue(wallpaper.set(image))
        val initial = Files.list(directory).use { it.findFirst().get() }
        val data = Files.readAllBytes(initial)
        assertFalse(wallpaper.set(image) { false })
        assertEquals(1, applied)
        assertArrayEquals(data, Files.readAllBytes(initial))
        assertEquals(1L, Files.list(directory).use { it.count() })
    }

    @Test fun manualWallpaperKeepsTheLastWorkingImage() = runBlocking {
        val image = renderIcon(128).use { it.toComposeImageBitmap() }
        for (format in listOf("bmp", "png")) {
            val directory = folder.newFolder(format).toPath()
            val applied = mutableListOf<Path>()
            var reject = false
            val wallpaper = DesktopWallpaper(directory, format) { file ->
                check(!reject)
                assertEquals(directory, file.parent)
                val decoded = ImageIO.read(file.toFile())
                assertEquals(128, decoded.width)
                assertEquals(128, decoded.height)
                applied += listOf(file)
            }
            wallpaper.set(image)
            wallpaper.set(image)
            assertNotEquals(applied[0], applied[1])
            reject = true
            assertTrue(runCatching { wallpaper.set(image) }.isFailure)
            assertTrue(Files.isRegularFile(applied.last()))
            assertEquals(1L, Files.list(directory).use { it.count() })
        }
    }
}
