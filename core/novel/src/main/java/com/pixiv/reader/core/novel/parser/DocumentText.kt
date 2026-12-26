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

// 手选 Markdown 把图片地址当普通文字。下载文件按原始内容定位，坐标发生变化时由宿主隔离进度。
fun parseDocumentText(
    raw: ByteArray,
    markdown: Boolean,
    checkActive: () -> Unit,
    maxLines: Int? = null,
    onAdjusted: (() -> Unit)? = null,
): NovelDocument {
    var changed = false
    val text = decodeDocumentText(raw) { changed = true }
    if (maxLines != null) require('\u0000' !in text && text.count { it == '\n' } <= maxLines)
    checkActive()
    val document = if (markdown) MarkdownNovelParser.parse(text, imagesAsText = true) else TxtNovelParser.parse(text)
    if (onAdjusted != null && (changed || (markdown && "![" in text &&
            document.fullText != MarkdownNovelParser.parse(text).fullText))) {
        onAdjusted()
    }
    checkActive()
    return document
}
