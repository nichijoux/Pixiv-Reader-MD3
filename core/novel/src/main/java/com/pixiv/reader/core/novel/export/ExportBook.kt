package com.pixiv.reader.core.novel.export

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument

data class ExportChapter(val title: String, val document: NovelDocument)

class ExportBook(
    val id: Long,
    val author: String,
    caption: String,
    val chapters: List<ExportChapter>,
    seriesTitle: String?,
    val textTitle: String = seriesTitle ?: chapters.first().title,
    val includeChapterTitles: Boolean = chapters.size > 1 || seriesTitle != null,
) {
    init {
        require(chapters.isNotEmpty())
    }

    val title = seriesTitle ?: chapters.first().title
    val metadata = buildList {
        if (author.isNotBlank()) add("作者：$author")
        if (!seriesTitle.isNullOrBlank()) add("系列：$seriesTitle")
        if (caption.isNotBlank()) add("简介：$caption")
    }
}

val CHAPTER_NUM_REGEX = Regex(
    """^(序章|第[\d零一二三四五六七八九十百千万]+[章卷]|终章|简章|后记|完本感言|上架感言|番外)(.*)$"""
)

internal fun extractChapterPrefix(title: String): String? =
    CHAPTER_NUM_REGEX.find(title)?.groupValues?.getOrNull(1)

/** [sectionIndex] 为 1 基章节序号（对应 EPUB SectionN）。 */
data class TocEntry(
    val sectionIndex: Int,
    val title: String,
    val isVolume: Boolean,
    val children: List<Pair<Int, String>> = emptyList(),
)

fun ExportBook.buildTocHierarchy(): List<TocEntry> {
    val result = mutableListOf<TocEntry>()
    var children: MutableList<Pair<Int, String>>? = null
    chapters.forEachIndexed { index, chapter ->
        val title = chapter.title
        val nested = children
        if (extractChapterPrefix(title)?.endsWith("卷") == true) {
            val volume = mutableListOf<Pair<Int, String>>()
            result += TocEntry(index + 1, title, isVolume = true, children = volume)
            children = volume
        } else if (nested != null) {
            nested += (index + 1) to title
        } else {
            result += TocEntry(index + 1, title, isVolume = false)
        }
    }
    return result
}

fun ExportBook.buildTxt(): String = buildString {
    appendLine(textTitle)
    metadata.forEach(::appendLine)
    appendLine()
    chapters.forEach { (title, document) ->
        if (includeChapterTitles) {
            appendLine(title)
        }
        document.blocks.forEach { block ->
            when (block) {
                // 去全角缩进：TXT 无内置样式，缩进字符应由阅读器/排版层控制，文件本体不留
                is NovelBlock.Paragraph -> appendLine(block.text.trimStart())
                is NovelBlock.Heading -> {
                    appendLine()
                    appendLine(block.text)
                    appendLine()
                }
                is NovelBlock.Quote -> appendLine("> ${block.text.trimStart()}")
                is NovelBlock.Image -> Unit
                is NovelBlock.Separator -> appendLine(block.symbol)
            }
        }
        appendLine()
    }
}

/** 插图按全局块序与 [images] 对齐（null 占位跳过），以 base64 data URI 内嵌免外部资源目录。 */
fun ExportBook.buildMarkdown(images: List<ExportImage?> = emptyList()): String = buildString {
    appendLine("# $textTitle")
    metadata.forEach { appendLine("> $it") }
    appendLine()
    var imgIdx = 0
    chapters.forEach { (title, document) ->
        if (includeChapterTitles) {
            appendLine("---")
            appendLine("## $title")
            appendLine("---")
        }
        document.blocks.forEach { block ->
            when (block) {
                is NovelBlock.Paragraph -> appendLine(block.text)
                is NovelBlock.Heading -> appendLine("#".repeat(block.level.coerceIn(1, 6)) + " " + block.text)
                is NovelBlock.Quote -> appendLine("> ${block.text}")
                is NovelBlock.Image -> {
                    val img = images.getOrNull(imgIdx)
                    imgIdx++
                    if (img != null) {
                        val data = java.util.Base64.getEncoder().encodeToString(img.bytes)
                        appendLine("![插图](data:${img.mime};base64,$data)")
                    }
                }
                is NovelBlock.Separator -> appendLine("---")
            }
        }
        appendLine()
    }
}
