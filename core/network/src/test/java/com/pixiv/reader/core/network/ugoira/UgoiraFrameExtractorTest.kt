package com.pixiv.reader.core.network.ugoira

import com.pixiv.api.model.GifFrame
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import com.pixiv.reader.testing.DownloadSamples
import org.junit.rules.TemporaryFolder

class UgoiraFrameExtractorTest {
    @Test fun malformedFrameNamesAndEmptyManifestsAreNotPublished() {
        for (names in DownloadSamples.invalidFrames) {
            val zip = temporary.newFile().apply { writeBytes(DownloadSamples.archive(names)) }
            val directory = temporary.newFolder()
            assertTrue(names.toString(), runCatching {
                UgoiraFrameExtractor.unzip(zip, directory, names.map { GifFrame(it, 30) })
            }.isFailure)
            assertTrue(directory.listFiles()!!.isEmpty())
        }
    }

    @Test fun sharedFramesArePlayedInMetadataOrderWithRepeats() {
        val zip = temporary.newFile().apply { writeBytes(DownloadSamples.archive()) }
        val frames = UgoiraFrameExtractor.unzip(zip, temporary.newFolder(),
            DownloadSamples.frameTimes.map { (file, delay) -> GifFrame(file, delay) })
        assertEquals(DownloadSamples.frameBytes, frames.map { it.file.readBytes().single().toInt() })
        assertEquals(DownloadSamples.frameTimes, frames.map { it.file.name to it.delayMs })
    }

    @Test fun cancellationDuringExtractionDoesNotPublishAnIncompleteFrame() {
        val dir = temporary.newFolder()
        val source = zip(DownloadSamples.interrupted)
        var checks = 0
        val result = runCatching {
            UgoiraFrameExtractor.unzip(source, dir, listOf(GifFrame(NAME, 50))) {
                if (++checks == 6) throw kotlinx.coroutines.CancellationException()
            }
        }
        assertTrue(result.exceptionOrNull() is kotlinx.coroutines.CancellationException)
        assertNoTemporaryFrames(dir)
        assertFalse(File(dir, NAME).exists())
        assertTrue(source.isFile)
    }

    @Test fun delaysAndArchiveQualityUseSharedDefaults() {
        val metadata = com.pixiv.api.model.UgoiraMetadata(com.pixiv.api.model.ZipUrls("preview", "full"))
        assertEquals("full", metadata.archiveUrl(highQuality = true))
        assertEquals("preview", metadata.archiveUrl(highQuality = false))
        assertEquals("preview", metadata.copy(zip_urls = com.pixiv.api.model.ZipUrls("preview", " ")).archiveUrl(true))
        val source = zip(byteArrayOf(1))
        val frames = UgoiraFrameExtractor.unzip(source, temporary.newFolder(), listOf(
            GifFrame(NAME), GifFrame(NAME, -3), GifFrame(NAME, Int.MAX_VALUE),
        ))
        assertEquals(listOf(80, 10, 60_000), frames.map { it.delayMs })
    }

    @get:Rule val temporary = TemporaryFolder()

    @Test
    fun `空帧短帧和等长损坏帧均按 ZIP 重新生成`() {
        val content = "complete frame".toByteArray()
        val zip = zip(content)
        for (bad in listOf(byteArrayOf(), byteArrayOf(1), ByteArray(content.size) { 9 })) {
            val dir = temporary.newFolder()
            val frame = File(dir, NAME).apply { writeBytes(bad) }

            val result = UgoiraFrameExtractor.unzip(zip, dir, listOf(GifFrame(NAME, 80)))

            assertArrayEquals(content, frame.readBytes())
            assertEquals(listOf(UgoiraFrame(frame, 80)), result)
            assertNoTemporaryFrames(dir)
        }
    }

    @Test
    fun `完整缓存帧保持原文件不重写`() {
        val content = "complete frame".toByteArray()
        val zip = zip(content)
        val dir = temporary.newFolder()
        val frame = File(dir, NAME).apply { writeBytes(content) }
        assertTrue(frame.setLastModified(1_234_000L))
        val timestamp = frame.lastModified()

        UgoiraFrameExtractor.unzip(zip, dir, listOf(GifFrame(NAME, 80)))

        assertEquals(timestamp, frame.lastModified())
        assertArrayEquals(content, frame.readBytes())
        assertNoTemporaryFrames(dir)
    }

    @Test fun intactPreviousFrameCannotHideADamagedOriginalArchive() {
        val content = "previous frame".toByteArray()
        val zip = zip(content)
        val dir = temporary.newFolder()
        val frame = File(dir, NAME).apply { writeBytes(content) }
        val bytes = zip.readBytes()
        val offset = 30 + littleEndianShort(bytes, 26) + littleEndianShort(bytes, 28)
        bytes[offset] = (bytes[offset].toInt() xor 1).toByte()
        zip.writeBytes(bytes)
        val result = runCatching { UgoiraFrameExtractor.unzip(zip, dir, listOf(GifFrame(NAME, 80))) }
        assertTrue(result.exceptionOrNull() is IOException)
        assertArrayEquals(content, frame.readBytes())
        assertNoTemporaryFrames(dir)
    }

    @Test
    fun `ZIP 内容 CRC 不匹配时不得发布正式帧且清理本次临时文件`() {
        val zip = zip("complete frame".toByteArray())
        val bytes = zip.readBytes()
        val nameLength = littleEndianShort(bytes, 26)
        val extraLength = littleEndianShort(bytes, 28)
        val offset = 30 + nameLength + extraLength
        bytes[offset] = (bytes[offset].toInt() xor 1).toByte()
        zip.writeBytes(bytes)
        val dir = temporary.newFolder()

        try {
            UgoiraFrameExtractor.unzip(zip, dir, listOf(GifFrame(NAME, 80)))
            fail("corrupt zip must fail")
        } catch (_: IOException) {
            assertFalse(File(dir, NAME).exists())
            assertNoTemporaryFrames(dir)
        }
    }

    @Test
    fun `缺少 ZIP entry 时不能因同名缓存文件存在而跳过错误`() {
        val zip = zip(byteArrayOf(1), entryName = "other.jpg")
        val dir = temporary.newFolder()
        File(dir, NAME).writeBytes(byteArrayOf(1))

        try {
            UgoiraFrameExtractor.unzip(zip, dir, listOf(GifFrame(NAME, 80)))
            fail("missing frame must fail")
        } catch (_: IOException) {
            assertNoTemporaryFrames(dir)
        }
    }

    @Test
    fun `嵌套帧路径发布到目标目录并保留延时下限和空文件名规则`() {
        val content = byteArrayOf(1, 2, 3)
        val zip = zip(content, "nested/$NAME")
        val dir = temporary.newFolder()

        val frames = UgoiraFrameExtractor.unzip(
            zip, dir, listOf(GifFrame(null, 20), GifFrame("nested/$NAME", 1)),
        )

        assertEquals(1, frames.size)
        assertEquals(10, frames.single().delayMs)
        assertEquals(File(dir, NAME), frames.single().file)
        assertArrayEquals(content, frames.single().file.readBytes())
        assertNoTemporaryFrames(dir)
    }

    private fun zip(content: ByteArray, entryName: String = NAME): File = temporary.newFile().apply {
        ZipOutputStream(outputStream()).use { output ->
            val entry = ZipEntry(entryName).apply {
                method = ZipEntry.STORED
                size = content.size.toLong()
                compressedSize = size
                crc = CRC32().apply { update(content) }.value
            }
            output.putNextEntry(entry)
            output.write(content)
            output.closeEntry()
        }
    }

    private fun littleEndianShort(bytes: ByteArray, offset: Int) =
        (bytes[offset].toInt() and 255) or ((bytes[offset + 1].toInt() and 255) shl 8)

    private fun assertNoTemporaryFrames(dir: File) {
        assertFalse(dir.listFiles().orEmpty().any { it.extension == "part" })
    }

    private companion object {
        const val NAME = "000000.jpg"
    }
}
