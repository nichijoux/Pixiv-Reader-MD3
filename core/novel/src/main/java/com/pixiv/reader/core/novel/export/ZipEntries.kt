package com.pixiv.reader.core.novel.export

import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

fun escapeXml(s: String): String {
    var result: StringBuilder? = null
    var start = 0
    for ((index, c) in s.withIndex()) {
        val replacement = when (c) {
            '&' -> "&amp;"
            '<' -> "&lt;"
            '>' -> "&gt;"
            '"' -> "&quot;"
            '\'' -> "&apos;"
            else -> if (c < ' ' && c != '\t' && c != '\n' && c != '\r' || c >= '\uFFFE') "" else continue
        }
        if (result == null) result = StringBuilder(s.length)
        result.append(s, start, index).append(replacement)
        start = index + 1
    }
    return result?.append(s, start, s.length)?.toString() ?: s
}

fun ZipOutputStream.writeEntry(name: String, content: String) {
    writeEntry(name, content.toByteArray(Charsets.UTF_8))
}

@JvmOverloads
fun ZipOutputStream.writeEntry(name: String, content: ByteArray, stored: Boolean = false) {
    val entry = ZipEntry(name)
    if (stored) {
        entry.method = ZipEntry.STORED
        entry.size = content.size.toLong()
        entry.compressedSize = entry.size
        entry.crc = crc32(content)
    }
    putNextEntry(entry)
    write(content)
    closeEntry()
}

fun crc32(bytes: ByteArray): Long = CRC32().apply { update(bytes) }.value
