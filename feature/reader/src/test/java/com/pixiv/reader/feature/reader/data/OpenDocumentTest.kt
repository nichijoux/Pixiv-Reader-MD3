package com.pixiv.reader.feature.reader.data

import com.pixiv.reader.core.database.entity.ExportFormat
import java.io.ByteArrayOutputStream
import java.io.InputStream
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenDocumentTest {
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
