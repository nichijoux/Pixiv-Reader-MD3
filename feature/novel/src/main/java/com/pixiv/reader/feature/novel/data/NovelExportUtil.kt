package com.pixiv.reader.feature.novel.data

import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal fun escapeXml(s: String): String = buildString {
    for (c in s) {
        if (c < ' ' && c != '\t' && c != '\n' && c != '\r' || c >= '\uFFFE') continue
        when (c) {
            '&' -> append("&amp;")
            '<' -> append("&lt;")
            '>' -> append("&gt;")
            '"' -> append("&quot;")
            '\'' -> append("&apos;")
            else -> append(c)
        }
    }
}

internal fun ZipOutputStream.writeEntry(name: String, content: String) {
    writeEntry(name, content.toByteArray(Charsets.UTF_8))
}

internal fun ZipOutputStream.writeEntry(name: String, content: ByteArray) {
    putNextEntry(ZipEntry(name))
    write(content)
    closeEntry()
}

internal fun crc32(bytes: ByteArray): Long {
    val crc = CRC32()
    crc.update(bytes)
    return crc.value
}
