package com.pixiv.reader.app

import android.graphics.Bitmap
import android.graphics.Color
import android.media.MediaExtractor
import android.media.MediaFormat
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.common.media.GifFrameEncoder
import com.pixiv.reader.core.common.media.Mp4FrameEncoder
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnimationExportDeviceTest {
    private val durations = intArrayOf(75, 15, 130)
    private val colors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE)
    private val cache = InstrumentationRegistry.getInstrumentation().targetContext.cacheDir

    private fun frame(index: Int) = Bitmap.createBitmap(128, 96, Bitmap.Config.ARGB_8888).apply { eraseColor(colors[index]) }

    @Test fun mp4SamplesKeepTheShortMiddleFrameAndLastDuration() = runBlocking {
        val movie = File.createTempFile("animation-", ".mp4", cache)
        val extractor = MediaExtractor()
        try {
            val progress = mutableListOf<Int>()
            Mp4FrameEncoder().encode(128, 96, durations, ::frame, movie) { done, count ->
                assertEquals(3, count)
                progress += done
            }.getOrThrow()
            extractor.setDataSource(movie.path)
            val format = extractor.getTrackFormat(0)
            assertEquals("video/avc", format.getString(MediaFormat.KEY_MIME))
            extractor.selectTrack(0)
            val starts = mutableListOf<Long>()
            while (extractor.sampleTime >= 0) {
                starts += extractor.sampleTime
                if (!extractor.advance()) break
            }
            assertEquals(listOf(0L, 75_000L, 90_000L), starts)
            assertEquals(220_000L, format.getLong(MediaFormat.KEY_DURATION))
            assertEquals(listOf(1, 2, 3), progress)
        } finally {
            extractor.release()
            movie.delete()
        }
    }

    @Test fun cancellingEitherEncoderPreservesThePublishedCopy() = runBlocking {
        for (type in listOf("gif", "mp4")) {
            val original = File.createTempFile("previous-", ".$type", cache)
            val previous = "previous".encodeToByteArray()
            original.writeBytes(previous)
            try {
                val stopped = runCatching {
                    val interrupt: suspend (Int, Int) -> Unit = { _, _ -> throw CancellationException() }
                    if (type == "gif") {
                        GifFrameEncoder().encode(128, 96, durations, ::frame, original, onProgress = interrupt).getOrThrow()
                    } else {
                        Mp4FrameEncoder().encode(128, 96, durations, ::frame, original, interrupt).getOrThrow()
                    }
                }
                assertTrue(stopped.exceptionOrNull() is CancellationException)
                assertArrayEquals(previous, original.readBytes())
                assertFalse(File(original.path + ".tmp").exists())
            } finally {
                original.delete()
            }
        }
    }
}
