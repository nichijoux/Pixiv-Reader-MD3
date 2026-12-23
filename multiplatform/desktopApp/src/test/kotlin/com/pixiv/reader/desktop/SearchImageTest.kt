package com.pixiv.reader.desktop

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.awt.image.BufferedImage
import javax.imageio.ImageIO

class SearchImageTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun scalesAndReencodesToJpegBeforeConfirmation() {
        val input = folder.newFile("example.png")
        ImageIO.write(BufferedImage(3200, 1600, BufferedImage.TYPE_INT_ARGB), "png", input)
        val image = prepareSearchImage(input)
        assertEquals(input.name, image.name)
        val preview = ImageIO.read(image.jpeg.inputStream())
        assertEquals(1024, preview.width)
        assertEquals(512, preview.height)
        assertFalse(preview.colorModel.hasAlpha())
        assertEquals(0xff, image.jpeg[0].toInt() and 255)
        assertEquals(0xd8, image.jpeg[1].toInt() and 255)
        assertTrue(runCatching { prepareSearchImage(folder.newFile("empty.png")) }.isFailure)
    }
}
