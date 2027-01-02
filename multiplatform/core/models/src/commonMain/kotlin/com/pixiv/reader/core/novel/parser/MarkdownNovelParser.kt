package com.pixiv.reader.core.novel.parser

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument

object MarkdownNovelParser {

    private val HEADING_RE = Regex("^(#{1,6})\\s+(.*)$")
    private val QUOTE_RE = Regex("^>\\s?(.*)$")
    private val HR_RE = Regex("^(?:-{3,}|\\*{3,}|_{3,})\\s*$")
    private const val DATA_IMAGE = "](data:image/"

    fun parse(text: String, imagesAsText: Boolean = false): NovelDocument = parse(text, imagesAsText, null)

    fun parse(text: String, imagesAsText: Boolean, onImageTextChanged: (() -> Unit)?): NovelDocument {
        val raw = text.lineSequence()
            .mapNotNull { input ->
                val line = input.trimEnd()
                if (line.isEmpty()) return@mapNotNull null
                when (line[0]) {
                    '#' -> HEADING_RE.matchEntire(line)?.let { m ->
                        return@mapNotNull NovelBlock.Heading(m.groupValues[2].trim(), m.groupValues[1].length)
                    }
                    '>' -> QUOTE_RE.matchEntire(line)?.let { m ->
                        val quote = m.groupValues[1].trim()
                        if (quote.isNotEmpty()) return@mapNotNull NovelBlock.Quote(quote)
                    }
                    '-', '*', '_' -> if (HR_RE.matches(line)) return@mapNotNull NovelBlock.Separator()
                    '!' -> if (line.startsWith("![") && line.endsWith(')')) {
                        val marker = line.indexOf(if (imagesAsText) "](" else DATA_IMAGE, 2)
                        if (marker < 0) return@mapNotNull NovelBlock.Paragraph(line)
                        val caption = line.substring(2, marker)
                        if (!imagesAsText) return@mapNotNull NovelBlock.Image(line.substring(marker + 2, line.lastIndex), caption)
                        // 手选文件只显示图注。仅空图注的内联图在两种入口都不占正文位置。
                        val visible = caption.takeIf { it.isNotBlank() }
                        if (visible != null || DATA_IMAGE !in line) onImageTextChanged?.invoke()
                        return@mapNotNull visible?.let { NovelBlock.Paragraph(it) }
                    }
                }
                NovelBlock.Paragraph(line.trimStart())
            }
        return NovelDocument.fromBlocks(raw.asIterable())
    }
}
