package com.pixiv.reader.core.novel.parser

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

fun decodeDocumentText(raw: ByteArray): String {
    // 两种编码都严格解码，避免损坏的末尾字节被替换为乱码并写入阅读进度。
    val text = try {
        raw.decodeToString(throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        Charset.forName("GB18030").newDecoder().decode(ByteBuffer.wrap(raw)).toString()
    }
    return text.removePrefix("\uFEFF")
}
