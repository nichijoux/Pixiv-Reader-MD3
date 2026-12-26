package com.pixiv.reader.core.novel.export

import com.pixiv.reader.core.novel.export.PdfContent.Role
import com.pixiv.reader.core.novel.parser.NovelParser
import com.pixiv.reader.core.novel.model.NovelBlock

sealed class PdfContent {
    enum class Role { TITLE, METADATA, BODY, HEADING, QUOTE, SEPARATOR }

    data class Text(val text: String, val role: Role) : PdfContent()
    data class Picture(val bytes: ByteArray, val mime: String) : PdfContent() {

        override fun equals(other: Any?) = other is Picture && mime == other.mime && bytes.contentEquals(other.bytes)

        override fun hashCode() = 31 * bytes.contentHashCode() + mime.hashCode()
    }
}

// 书名、简介与章间空行由导出样式决定。按需转换插图，长篇 PDF 不复制整本排版列表。
fun ExportBook.pdfContents(
    images: List<ExportImage?>,
    active: () -> Unit,
    title: String = textTitle,
    description: List<String> = metadata,
    separateSections: Boolean = true,
    picture: (ExportImage) -> PdfContent.Picture? = { PdfContent.Picture(it.bytes, it.mime) },
): Sequence<PdfContent> = sequence {
    yield(PdfContent.Text(title, Role.TITLE))
    description.forEach { yield(PdfContent.Text(it, Role.METADATA)) }
    val space = PdfContent.Text("\n", Role.BODY)
    if (separateSections) yield(space)
    forEachPdfBlock(
        images, active,
        text = { block ->
            when (block) {
                is NovelBlock.Paragraph -> yield(PdfContent.Text(block.text, Role.BODY))
                is NovelBlock.Heading -> {
                    val heading = if (separateSections) "\n${block.text}\n" else block.text
                    yield(PdfContent.Text(heading, Role.HEADING))
                }
                is NovelBlock.Quote -> {
                    val quote = if (separateSections) "> ${block.text.removePrefix(NovelParser.PARAGRAPH_INDENT)}" else block.text
                    yield(PdfContent.Text(quote, Role.QUOTE))
                }
                is NovelBlock.Separator -> yield(PdfContent.Text(block.symbol, Role.SEPARATOR))
                is NovelBlock.Image -> Unit
            }
        },
        picture = { image -> picture(image)?.let { yield(it) } },
        endChapter = { if (separateSections) yield(space) },
    )
}

// 图片按正文中的槽位逐一消费，跳过缺失项时不改变后续图片与章节的对应关系。
internal inline fun ExportBook.forEachPdfBlock(
    images: List<ExportImage?>,
    checkActive: () -> Unit,
    text: (NovelBlock) -> Unit,
    picture: (ExportImage) -> Unit,
    endChapter: () -> Unit = {},
) {
    var index = 0
    for (chapter in chapters) {
        checkActive()
        if (includeChapterTitles) text(NovelBlock.Heading(chapter.title.pdfBreaks(), 1))
        for (block in chapter.document.blocks) {
            checkActive()
            when (block) {
                is NovelBlock.Image -> images.getOrNull(index++)?.let(picture)
                is NovelBlock.Paragraph -> text(block.copy(text = block.text.trimStart().pdfBreaks()))
                is NovelBlock.Heading -> text(block.copy(text = block.text.pdfBreaks()))
                is NovelBlock.Quote -> text(block.copy(text = block.text.pdfBreaks()))
                is NovelBlock.Separator -> text(block)
            }
        }
        endChapter()
    }
}

private fun String.pdfBreaks() = if ('\r' in this) replace("\r\n", "\n").replace('\r', '\n') else this

fun pdfImageScale(width: Int, height: Int, availableWidth: Float, availableHeight: Float): Float =
    if (width <= 0 || height <= 0) 0f else minOf(1f, availableWidth / width, availableHeight / height)
