package com.pixiv.reader.core.novel.export

import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import org.junit.Assert.*
import org.junit.Test

class ExportEntriesTest {
    @Test fun imageValuesCompareBinaryContentAndDimensions() {
        val original = ExportImage("a.jpg", byteArrayOf(0, 1, -1), width = 3, height = 4)
        val copy = original.copy(bytes = original.bytes.copyOf())
        assertEquals(original, copy)
        assertEquals(original.hashCode(), copy.hashCode())
        assertNotEquals(original, copy.copy(width = 4))
        assertNotEquals(original, copy.copy(bytes = byteArrayOf(0, 1)))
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
