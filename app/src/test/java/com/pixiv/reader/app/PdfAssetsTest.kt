package com.pixiv.reader.app

import java.io.FileNotFoundException
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfAssetsTest {
    private val maps = "com/tom_roush/fontbox/resources/cmap/"
    private val cjk = "pdf_fonts/DroidSansFallbackFull.ttf"

    private fun resource(path: String) = checkNotNull(javaClass.getResourceAsStream("/$path")) { path }

    private fun ByteArray.digest() = MessageDigest.getInstance("SHA-256")
        .digest(this).joinToString("") { "%02x".format(it) }

    @Test fun fontMatchesTheOriginalWithMixedReadsAndUnalignedBuffers() {
        PdfAssets.open(cjk, ::resource).use { input ->
            val expected = "acb6440a713d880a13a21b468ba7cd43f5a2b2934972e51be791c880730777b8"
            val output = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(1024)
            while (true) {
                val next = input.read()
                if (next == -1) break
                output.write(next)
                val count = input.read(buffer, 3, 1016)
                if (count < 0) break
                output.write(buffer, 3, count)
            }
            assertEquals(4033420, output.size())
            assertEquals(expected, output.toByteArray().digest())
        }
    }

    @Test fun normalExportDoesNotInflateTheArchive() {
        for (path in listOf(maps + "Identity-H", maps + "Identity-V", "pdf_fonts/DejaVuSans.ttf")) {
            PdfAssets.open(path) {
                assertEquals(path, it)
                resource(it)
            }.use { input -> assertTrue(input.read() >= 0) }
        }
    }

    @Test fun additionalMappingsAreLoadedIndependentlyAndMissingEntriesFail() {
        for ((name, sha) in mapOf(
            "Adobe-GB1-UCS2" to "039bec9e3e378ba479b5fe458aed57743d2d469d037ea5489a9f86c40c09e997",
            "UniJIS-UTF16-H" to "d2fd8b3c6001ea398c04e0f910e0bc63819405e5ae63a167d93d2a2160466afa",
        )) {
            PdfAssets.open(maps + name, ::resource).use { assertEquals(sha, it.readBytes().digest()) }
        }
        assertThrows(FileNotFoundException::class.java) {
            PdfAssets.open(maps + "unavailable", ::resource)
        }
    }
}
