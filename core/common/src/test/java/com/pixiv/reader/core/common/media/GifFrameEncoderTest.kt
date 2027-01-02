package com.pixiv.reader.core.common.media

import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GifFrameEncoderTest {
    @Test fun fullDictionaryResetsPreservePixelsAndPaletteAcrossFrames() = runBlocking {
        val random = Random(618)
        val pixels = GifPixels(257, 131, alpha = true)
        val frames = listOf(
            IntArray(pixels.argb.size) { 0xff000000.toInt() or random.nextInt(256) },
            IntArray(pixels.argb.size) { if (it % 11 == 0) 0 else 0xff123400.toInt() or random.nextInt(255) },
        )
        val output = ByteArrayOutputStream()
        GifWriter.encodePixels(intArrayOf(40, 80), { index ->
            frames[index].copyInto(pixels.argb)
            pixels
        }, output)
        val reader = ImageIO.getImageReadersByFormatName("gif").next()
        try {
            ImageIO.createImageInputStream(output.toByteArray().inputStream()).use { stream ->
                reader.input = stream
                assertEquals(frames.size, reader.getNumImages(true))
                for ((index, expected) in frames.withIndex()) {
                    val image = reader.read(index)
                    val decoded = image.getRGB(0, 0, pixels.width, pixels.height, null, 0, pixels.width)
                    assertTrue(expected.contentEquals(decoded))
                }
            }
        } finally {
            reader.dispose()
        }
    }

    @Test fun cumulativeCentisecondsPreserveShortFramesAndTheLoop() = runBlocking {
        val output = ByteArrayOutputStream()
        GifWriter.encodePixels(intArrayOf(75, 15, 130), { i ->
            GifPixels(4, 4).apply { argb.fill(0xff000000.toInt() or (0xff shl (i * 8))) }
        }, output)
        val bytes = output.toByteArray()
        val controls = (0..bytes.size - 8).filter { i ->
            bytes[i] == 0x21.toByte() && bytes[i + 1] == 0xf9.toByte() && bytes[i + 2] == 4.toByte()
        }
        assertEquals(listOf(8, 1, 13), controls.map { i ->
            (bytes[i + 4].toInt() and 255) or ((bytes[i + 5].toInt() and 255) shl 8)
        })
        val loop = String(bytes, Charsets.ISO_8859_1).indexOf("NETSCAPE2.0")
        assertTrue(loop > 0)
        assertEquals(listOf(3, 1, 0, 0, 0), bytes.copyOfRange(loop + 11, loop + 16).map(Byte::toInt))
    }

    @Test
    fun `encodePixels outputs valid GIF89a header loop extension and trailer`() = runBlocking {
        val width = 16
        val height = 12
        val frame1 = IntArray(width * height) { i ->
            val r = (i * 7) and 0xFF
            val g = (i * 13) and 0xFF
            val b = (i * 19) and 0xFF
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val frame2 = IntArray(width * height) { i ->
            val r = 255 - ((i * 5) and 0xFF)
            val g = (i * 11) and 0xFF
            val b = 255 - ((i * 3) and 0xFF)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val frames = listOf(frame1, frame2)
        val delays = intArrayOf(60, 120)
        val out = ByteArrayOutputStream()
        val progress = mutableListOf<Pair<Int, Int>>()

        GifWriter.encodePixels(
            delaysMs = delays,
            frameAt = { i -> GifPixels(width, height).apply { frames[i].copyInto(argb) } },
            out = out,
            onProgress = { done, total -> progress += done to total },
        )

        val bytes = out.toByteArray()
        assertTrue(bytes.size > 32)
        assertEquals("GIF89a", String(bytes, 0, 6, Charsets.US_ASCII))
        assertEquals(width, (bytes[6].toInt() and 0xFF) or ((bytes[7].toInt() and 0xFF) shl 8))
        assertEquals(height, (bytes[8].toInt() and 0xFF) or ((bytes[9].toInt() and 0xFF) shl 8))
        assertEquals(0x3B, bytes.last().toInt() and 0xFF)
        assertTrue(String(bytes, Charsets.ISO_8859_1).contains("NETSCAPE2.0"))
        assertEquals(listOf(1 to 2, 2 to 2), progress)
    }
}
