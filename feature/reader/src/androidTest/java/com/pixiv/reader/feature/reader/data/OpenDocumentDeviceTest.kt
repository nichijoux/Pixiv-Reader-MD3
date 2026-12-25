package com.pixiv.reader.feature.reader.data

import androidx.core.content.FileProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.testing.DocumentSamples
import java.io.File
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OpenDocumentDeviceTest {
    @Test fun contentUriUsesTheSameBytesForTextAndMarkdown() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().context
        val folder = File(context.cacheDir, "document-samples").apply { mkdirs() }
        for (extension in listOf("txt", "md")) {
            val file = File.createTempFile("book", ".$extension", folder)
            try {
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.document.samples", file)
                suspend fun open(bytes: ByteArray): OpenDocument? {
                    file.writeBytes(bytes)
                    return openDocument(context, uri.toString())
                }
                with(DocumentSamples) {
                    for (input in listOf(utf8, bom, gb18030)) {
                        assertEquals(text, open(input)?.document?.fullText)
                    }
                    assertNull(open(truncated))
                }
            } finally {
                file.delete()
            }
        }
    }
}
