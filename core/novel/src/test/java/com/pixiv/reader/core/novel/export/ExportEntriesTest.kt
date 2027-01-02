package com.pixiv.reader.core.novel.export

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class ExportEntriesTest {
    private val gif = Base64.getDecoder().decode("R0lGODlhAQABAIAAAAAAAP///ywAAAAAAQABAAACAUwAOw==")

    @Test fun gifCanvasAndFragmentKeepIllustrationsInTheRightSlot() {
        assertEquals(1 to 1, imageDimensions(gif))
        val canvas = gif.copyOf().apply {
            this[4] = '7'.code.toByte()
            this[6] = 65
            this[7] = 1
            this[8] = 2
        }
        assertEquals(321 to 2, imageDimensions(canvas))
        assertNull(imageDimensions(gif.copyOf(10)))
        assertNull(imageDimensions(gif.copyOf().apply { this[8] = 0 }))
        assertNull(imageDimensions(gif.copyOf().apply { this[4] = 'x'.code.toByte() }))
        assertEquals(EpubImageRef("figure.gif", "image/gif"), imageReference("figure", "https://i.pximg.net/图.GIF#2"))
    }

    @Test fun imageValuesCompareBinaryContentAndDimensions() {
        val original = ExportImage("a.jpg", byteArrayOf(0, 1, -1), width = 3, height = 4)
        val copy = original.copy(bytes = original.bytes.copyOf())
        assertEquals(original, copy)
        assertEquals(original.hashCode(), copy.hashCode())
        assertNotEquals(original, copy.copy(width = 4))
        assertNotEquals(original, copy.copy(bytes = byteArrayOf(0, 1)))
    }

    @Test fun docxStoresCompressedMediaWithSizeAndCrcAndDeflatesXml() {
        val images = listOf(
            ExportImage("image1.jpg", byteArrayOf(-1, -40, -1, -39)),
            null,
            ExportImage("image3.png", byteArrayOf(-119, 80, 78, 71), "image/png"),
            ExportImage("image4.webp", byteArrayOf(82, 73, 70, 70), "image/webp"),
            ExportImage("image5.gif", gif, "image/gif", 1, 1),
        )
        val doc = NovelDocument(images.map { NovelBlock.Image(it?.ref.orEmpty()) }, "")
        val book = ExportBook(1, "作者", "", listOf(ExportChapter("图", doc)), null)
        val out = ByteArrayOutputStream()
        book.writeDocx(out, images)
        val expected = images.filterNotNull().associateBy { "word/media/" + it.ref }
        val seen = mutableListOf<String>()
        ZipInputStream(out.toByteArray().inputStream()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                val bytes = zip.readBytes()
                val image = expected[entry.name]
                if (image == null) {
                    assertEquals(ZipEntry.DEFLATED, entry.method)
                } else {
                    assertEquals(ZipEntry.STORED, entry.method)
                    assertArrayEquals(image.bytes, bytes)
                    assertEquals(image.bytes.size.toLong(), entry.size)
                    assertEquals(entry.size, entry.compressedSize)
                }
                assertEquals(crc32(bytes), entry.crc)
                seen += entry.name
            }
        }
        assertEquals(5 + expected.size, seen.size)
        assertEquals(expected.keys.toList(), seen.filter { it.startsWith("word/media/") })
    }

    @Test fun xmlControlsAndZipEntriesKeepUtf8AndCrc() {
        val xml = escapeXml("\u0000\u0001\u000B\r\n\t<&>\"'潮𠀀\uFFFE\uFFFF")
        assertEquals("\r\n\t&lt;&amp;&gt;&quot;&apos;潮𠀀", xml)
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use {
            it.writeEntry("正文.xml", xml)
            it.writeEntry("a.jpg", byteArrayOf(0, -1))
        }
        ZipInputStream(out.toByteArray().inputStream()).use {
            val entry = it.nextEntry
            assertEquals("正文.xml", entry.name)
            assertEquals(xml, it.readBytes().decodeToString())
            assertEquals(crc32(xml.encodeToByteArray()), entry.crc)
            assertEquals("a.jpg", it.nextEntry.name)
            assertArrayEquals(byteArrayOf(0, -1), it.readBytes())
            assertNull(it.nextEntry)
        }
    }
}
