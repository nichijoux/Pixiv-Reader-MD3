package com.pixiv.reader.core.novel.parser

import com.pixiv.reader.core.novel.model.NovelDocument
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

// 手选 Markdown 只显示图注。宿主在转码、去除 BOM 或正文位置改变时隔离进度。
fun parseDocumentText(
    raw: ByteArray,
    markdown: Boolean,
    checkActive: () -> Unit,
    maxLines: Int? = null,
    onAdjusted: (() -> Unit)? = null,
): NovelDocument {
    var changed = false
    val markChanged = { changed = true }
    val text = decodeDocumentText(raw, markChanged)
    if (maxLines != null) {
        require(maxLines >= 0)
        var breaks = 0
        // Markdown 的 lineSequence 也按单独 CR 换行，TXT 只按 LF。CRLF 一律只计一次。
        for (index in text.indices) {
            val c = text[index]
            require(c != '\u0000')
            if (c == '\n' || markdown && c == '\r' && text.getOrNull(index + 1) != '\n') {
                require(++breaks <= maxLines)
            }
        }
    }
    checkActive()
    val document = if (markdown) {
        MarkdownNovelParser.parse(text, imagesAsText = true, onImageTextChanged = markChanged)
    } else TxtNovelParser.parse(text)
    if (changed) onAdjusted?.invoke()
    checkActive()
    return document
}
