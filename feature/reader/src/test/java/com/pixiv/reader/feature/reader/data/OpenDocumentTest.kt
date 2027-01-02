package com.pixiv.reader.feature.reader.data

import com.pixiv.reader.core.novel.parser.documentFormat
import com.pixiv.reader.core.novel.parser.copyDocumentTo
import com.pixiv.reader.core.novel.parser.decodeDocumentText
import com.pixiv.reader.core.novel.parser.readSelectedDocument
import com.pixiv.reader.core.database.entity.ExportFormat
import com.pixiv.reader.testing.DocumentSamples
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenDocumentTest {
    @Test fun sharedTextBytesUseStrictDecoding() {
        with(DocumentSamples) {
            for (bytes in listOf(utf8, bom, gb18030)) assertEquals(text, decodeDocumentText(bytes))
            assertThrows(CharacterCodingException::class.java) { decodeDocumentText(truncated) }
        }
    }

    @Test fun onlyUnchangedUtf8MayShareDownloadedOffsets() {
        with(DocumentSamples) {
            for (bytes in listOf(utf8, bom, gb18030)) {
                var adjusted = 0
                assertEquals(text, decodeDocumentText(bytes) { adjusted++ })
                assertEquals(if (bytes.contentEquals(utf8)) 0 else 1, adjusted)
            }
        }
    }

    @Test fun decodesUtf8AndGb18030ButRejectsTruncatedInput() {
        val text = "章节𠀀"
        assertEquals(text, decodeDocumentText(("\uFEFF" + text).encodeToByteArray()))
        assertEquals(text, decodeDocumentText(text.toByteArray(Charset.forName("GB18030"))))
        assertThrows(CharacterCodingException::class.java) { decodeDocumentText(byteArrayOf(0x81.toByte())) }
    }

    @Test fun markdownBudgetCountsCrLfOnceAndAlsoLimitsStandaloneCr() {
        fun open(text: String, limit: Int, format: ExportFormat = ExportFormat.MARKDOWN) = readSelectedDocument(
            format, 8L * 1024 * 1024, {}, { text.byteInputStream() }, { error("意外的 EPUB") }, maxLines = limit,
        )?.fullText
        for (ending in listOf("\n", "\r\n", "\r")) {
            assertEquals("甲\n乙", open("甲${ending}乙", 1))
            assertThrows(IllegalArgumentException::class.java) { open("甲${ending}乙$ending", 1) }
        }
        val mixed = "甲\r乙\r\n丙\n丁\r"
        assertEquals("甲\n乙\n丙\n丁", open(mixed, 4))
        assertThrows(IllegalArgumentException::class.java) { open(mixed, 3) }
        assertThrows(IllegalArgumentException::class.java) { open("a\r".repeat(150_001) + "z", 150_000) }
        assertEquals("甲\r乙", open("甲\r乙", 0, ExportFormat.TXT))
    }

    @Test fun onlyChangedMarkdownTextIsolatedFromDownloadedPositions() {
        fun adjusted(input: String): Boolean {
            var changed = false
            readSelectedDocument(ExportFormat.MARKDOWN, 4096, {}, { input.byteInputStream() },
                { error("意外的 EPUB") }, maxLines = 5, onAdjusted = { changed = true })
            return changed
        }
        assertEquals(false, adjusted("甲\r![](data:image/jpeg;base64,AA==)\r乙"))
        assertEquals(false, adjusted("甲![图](https://example.invalid/a)"))
        assertEquals(true, adjusted("甲\r![图](data:image/jpeg;base64,AA==)\r乙"))
        assertEquals(true, adjusted("甲\n![](file:///hidden)\n乙"))
        assertEquals(true, adjusted("\uFEFF甲"))
    }

    @Test fun formatPrefersKnownExtensionsAndRejectsOtherDocuments() {
        assertEquals(ExportFormat.MARKDOWN, documentFormat("BOOK.MD", "text/plain"))
        assertEquals(ExportFormat.MARKDOWN, documentFormat("book.markdown", null))
        assertEquals(ExportFormat.EPUB, documentFormat("book.epub", "application/octet-stream"))
        assertEquals(ExportFormat.TXT, documentFormat("1.txt", null))
        assertEquals(ExportFormat.TXT, documentFormat(null, "text/plain; charset=utf-8"))
        assertEquals(null, documentFormat("other.pdf", "text/plain"))
        assertEquals(null, documentFormat(null, null))
    }

    @Test fun unknownLengthProviderCannotExceedByteBudget() = runTest {
        fun input() = object : InputStream() {
            var left = 10_000
            override fun read(): Int = if (left-- > 0) 1 else -1
        }
        val exact = ByteArrayOutputStream()
        input().copyDocumentTo(exact, 10_000)
        assertEquals(10_000, exact.size())
        val tooLarge = ByteArrayOutputStream()
        val failure = runCatching { input().copyDocumentTo(tooLarge, 9_999) }.exceptionOrNull()
        assertTrue(failure is IllegalArgumentException)
        assertTrue(tooLarge.size() <= 9_999)
    }
}
