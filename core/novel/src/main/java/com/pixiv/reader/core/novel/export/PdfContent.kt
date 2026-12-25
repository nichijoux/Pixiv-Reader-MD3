package com.pixiv.reader.core.novel.export

import com.pixiv.reader.core.novel.model.NovelBlock

// 只统一章标题、硬换行、缺图与宽高边界。字号、引用样式、字形回退和换页由绘制端决定。
fun ExportBook.forEachPdfBlock(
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
