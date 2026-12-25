package com.pixiv.reader.core.novel.parser

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

fun decodeDocumentText(raw: ByteArray, onAdjusted: () -> Unit = {}): String {
    // 两种编码都严格解码，避免损坏的末尾字节被替换为乱码并写入阅读进度。
    var legacy = false
    val text = try {
        raw.decodeToString(throwOnInvalidSequence = true)
    } catch (_: CharacterCodingException) {
        legacy = true
        Charset.forName("GB18030").newDecoder().decode(ByteBuffer.wrap(raw)).toString()
    }
    if (legacy || text.startsWith('\uFEFF')) onAdjusted()
    return text.removePrefix("\uFEFF")
}
