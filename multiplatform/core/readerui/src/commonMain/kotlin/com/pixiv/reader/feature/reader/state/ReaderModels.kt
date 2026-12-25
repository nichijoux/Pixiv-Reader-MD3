package com.pixiv.reader.feature.reader.state

import androidx.compose.ui.text.TextStyle
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument

/**
 * [novelId] = -1 表示当前小说（页内按 [charOffset] 跳转）；
 * 否则为系列内目标小说（点击打开该本阅读器，[charOffset] 恒为 0）。
 */
data class ReaderTocItem(
    val title: String,
    val novelId: Long = -1,
    val charOffset: Int = 0,
)

fun NovelDocument.documentHeadings(): List<ReaderTocItem> = blocks.mapNotNull { block ->
    if (block !is NovelBlock.Heading) return@mapNotNull null
    val title = block.text.trim()
    if (title.isEmpty()) null else ReaderTocItem(title, charOffset = block.startChar.coerceIn(0, textLength))
}

// 目录按钮可跳到正文内的小节。翻到页面边界只允许跨分册，未知的系列位置不可猜测。
fun List<ReaderTocItem>.adjacentChapter(index: Int, direction: Int, pageEdge: Boolean = false): ReaderTocItem? {
    if (direction != -1 && direction != 1) return null
    val headings = firstOrNull()?.novelId == -1L
    if (headings && pageEdge) return null
    if (index !in indices && !(headings && index == -1)) return null
    return getOrNull(index + direction)?.takeIf { if (headings) it.novelId == -1L else it.novelId > 0L }
}

fun List<ReaderTocItem>.headingIndexAt(offset: Int): Int {
    if (firstOrNull()?.novelId != -1L) return -1
    val index = binarySearchBy(offset) { it.charOffset }
    return if (index >= 0) index else -index - 2
}

sealed class PageElement {
    abstract val startChar: Int
    abstract val endChar: Int

    data class TextLine(
        val text: String,
        val style: TextStyle,
        override val startChar: Int,
        override val endChar: Int,
        val heightPx: Int,
        /** 两端对齐富余宽度（px，0 = 不拉伸）：段落中间行留给渲染期按词距/字距补足，末行与标题恒为 0。 */
        val justifyExtraPx: Float = 0f,
        val isQuote: Boolean = false,
    ) : PageElement()

    data class Gap(
        val heightPx: Int,
    ) : PageElement() {
        override val startChar: Int = 0
        override val endChar: Int = 0
    }

    data class Image(
        val url: String,
        val caption: String?,
        val heightPx: Int,
    ) : PageElement() {
        override val startChar: Int = 0
        override val endChar: Int = 0
    }
}

/** [indexForChar] 要求按正文顺序排列，纯图片页沿用上一页结束偏移，区间可为空。 */
interface CharAnchored {
    val startChar: Int
    val endChar: Int
}

data class ReaderPage(
    override val startChar: Int,
    override val endChar: Int,
    val elements: List<PageElement>,
) : CharAnchored

/**
 * 翻页/仿真模式的翻页单元：[columns] = 1 时 [left] 为整宽页且 [right] 恒为 null；
 * [columns] = 2 时两两配对，末页落单则 [right] 为 null（右半留白）。
 */
data class ReaderSpread(
    val left: ReaderPage?,
    val right: ReaderPage?,
    val columns: Int,
) : CharAnchored {
    override val startChar: Int
        get() = left?.startChar ?: right?.startChar ?: 0

    override val endChar: Int
        get() = right?.endChar ?: left?.endChar ?: 0
}

fun buildSpreads(pages: List<ReaderPage>, columns: Int): List<ReaderSpread> {
    if (pages.isEmpty()) return emptyList()
    return if (columns <= 1) {
        pages.map { ReaderSpread(left = it, right = null, columns = 1) }
    } else {
        pages.chunked(2) { pair ->
            ReaderSpread(
                left = pair.getOrNull(0),
                right = pair.getOrNull(1),
                columns = 2,
            )
        }
    }
}

enum class ReaderTapZone { LEFT, CENTER, RIGHT }

/** 触控九宫格分区判定（翻页与仿真手势管线共用）。 */
fun readerTapZone(x: Float, y: Float, width: Float, height: Float): ReaderTapZone =
    if (x >= width / 3f && x <= 2f * width / 3f && y >= height / 3f && y <= 2f * height / 3f) {
        ReaderTapZone.CENTER
    } else if (x < width / 2f) {
        ReaderTapZone.LEFT
    } else {
        ReaderTapZone.RIGHT
    }
