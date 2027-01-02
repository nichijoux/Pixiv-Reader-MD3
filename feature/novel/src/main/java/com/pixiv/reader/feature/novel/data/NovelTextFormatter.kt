package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.novel.export.CHAPTER_NUM_REGEX
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.parser.NovelParser
import com.pixiv.reader.core.novel.util.ChineseScriptConverter

/** 段末不在本集合内时视为硬换行，与下一行合并。 */
private const val PARAGRAPH_ENDS = """’－。.!！?？"”～~）)…】」—』=-·．※》"""

/** 按系列连续重排卷章号、合并硬换行并统一为简体中文标点和正文。 */
internal fun formatChapters(
    chapters: List<Pair<com.pixiv.api.model.Novel, NovelDocument>>,
    checkActive: () -> Unit = {},
): List<Pair<com.pixiv.api.model.Novel, NovelDocument>> {
    var volumeNum = 1
    var chapterNum = 1
    val title = CHAPTER_NUM_REGEX.toPattern().matcher("")
    fun renumber(text: String): String? {
        if (!title.reset(text).matches()) return null
        val prefix = if (title.group(1).orEmpty().endsWith("卷")) {
            chapterNum = 1
            "第${volumeNum++}卷"
        } else "第${chapterNum++}章"
        return "$prefix ${title.group(2).orEmpty().trim()}".trimEnd()
    }
    return chapters.map { (novel, document) -> novel to formatNovelDocument(document, checkActive, ::renumber) }
}

private fun formatNovelDocument(
    document: NovelDocument, checkActive: () -> Unit, renumber: (String) -> String?,
): NovelDocument {
    val newBlocks = mutableListOf<NovelBlock>()
    val line = StringBuilder()

    fun flush(tail: String = "") {
        val text = if (line.isEmpty()) tail else line.append(tail).toString()
        if (text.isEmpty()) return
        newBlocks.add(NovelBlock.Paragraph(NovelParser.PARAGRAPH_INDENT + formatText(text)))
        line.clear()
    }

    for ((index, block) in document.blocks.withIndex()) {
        if (index % 128 == 0) checkActive()
        when (block) {
            is NovelBlock.Image, is NovelBlock.Separator -> {
                flush()
                newBlocks.add(block)
            }

            is NovelBlock.Quote -> {
                flush()
                newBlocks.add(NovelBlock.Quote(formatText(block.text)))
            }

            is NovelBlock.Heading, is NovelBlock.Paragraph -> {
                val text = block.text.orEmpty().trim()
                val title = renumber(text)
                if (block is NovelBlock.Heading || title != null) {
                    flush()
                    newBlocks.add(NovelBlock.Heading(formatText(title ?: text), (block as? NovelBlock.Heading)?.level ?: 2))
                } else if (text.isNotEmpty()) {
                    if (text.last() in PARAGRAPH_ENDS) flush(text) else line.append(text)
                }
            }
        }
    }
    checkActive()
    flush()

    return NovelDocument.fromBlocks(newBlocks)
}

private val ellipsis = Regex("""\.{2,}|·{2,}|。{3,}""")

private fun formatText(s: String): String {
    var t = ChineseScriptConverter.toSimplified(s)
        .replace(',', '，')
        .replace(':', '：')
        .replace('(', '（')
        .replace(')', '）')
        .replace('!', '！')
        .replace("：　　", "：")
        .replace("：  ", "：")
        .replace('♥', '❤')
        .replace('♡', '❤')
        .replace('~', '～')
        .replace("屁穴", "菊穴")
        .replace("后穴", "菊穴")
        .replace("前穴", "蜜穴")
        .replace('?', '？')
        .trim()
    if (".." in t || "··" in t || "。。。" in t) t = t.replace(ellipsis, "……")
    return t.replace("……。", "……").replace("\uFE0F", "")
}
