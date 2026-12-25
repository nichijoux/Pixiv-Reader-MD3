package com.pixiv.reader.core.common.media

import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GifFrameEncoderTest {
    @Test fun cumulativeCentisecondsPreserveShortFramesAndTheLoop() = runBlocking {
        val output = ByteArrayOutputStream()
        GifFrameEncoder().encodePixels(4, 4, intArrayOf(75, 15, 130), { i ->
            IntArray(16) { 0xff000000.toInt() or (0xff shl (i * 8)) }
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

        GifFrameEncoder().encodePixels(
            width = width,
            height = height,
            delaysMs = delays,
            frameAt = { frames[it] },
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
