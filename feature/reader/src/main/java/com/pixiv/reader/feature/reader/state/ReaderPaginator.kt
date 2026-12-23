package com.pixiv.reader.feature.reader.state

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixiv.reader.core.novel.model.NovelBlock

/**
 * 行级排版引擎：把段落拆成独立 [PageElement.TextLine] 流，供分页与滚动模式共用，保证换行与锚点一致。
 */
internal class ReaderLineEngine(
    private val textMeasurer: TextMeasurer,
    private val baseStyle: TextStyle,
    private val density: Density,
    private val contentWidthPx: Int,
    internal val lineHeightPx: Int,
    private val imageHeightPx: Int,
    private val paragraphSpacingPx: Int,
    fixedWidth: Boolean = false,
) {
    /** 与 ReaderImageBlock 说明文字区（内边距 + labelMedium）对齐的预留高度，漏算会把后续文字挤出页底。 */
    internal val imagePaddingPx = with(density) { 8.dp.roundToPx() }
    internal val imageCaptionHeightPx =
        with(density) { 28.dp.roundToPx() }.coerceAtLeast(1)
    private val paragraphStyle = baseStyle.copy(textAlign = TextAlign.Start)
    private val continuationStyle = paragraphStyle.copy(textIndent = null)
    private val headingStyle = continuationStyle.copy(
        fontSize = baseStyle.fontSize * 1.25f,
        lineHeight = baseStyle.lineHeight * 1.15f,
    )
    private val firstLine = baseStyle.copy(textAlign = TextAlign.Justify, lineHeight = TextUnit.Unspecified)
    private val continuation = firstLine.copy(textIndent = null)
    private val heading = headingStyle.copy(lineHeight = TextUnit.Unspecified)
    private val separator = continuation.copy(textAlign = TextAlign.Center)
    private val headingHeightPx = with(density) { headingStyle.lineHeight.roundToPx() }.coerceAtLeast(1)
    private val gap = PageElement.Gap(paragraphSpacingPx)
    // Skia 对短段落先收缩宽度再加首行缩进，可能丢失缩进或额外换行。与渲染栏宽保持一致。
    private val constraints = if (fixedWidth) Constraints.fixedWidth(contentWidthPx) else Constraints(maxWidth = contentWidthPx)

    fun buildElements(blocks: List<NovelBlock>, checkActive: () -> Unit): List<PageElement> {
        val elements = ArrayList<PageElement>(blocks.size)
        var cursor = 0

        fun addGap() {
            if (paragraphSpacingPx > 0 && elements.isNotEmpty()) elements.add(gap)
        }

        for (block in blocks) {
            checkActive()
            when (block) {
                is NovelBlock.Image -> elements.add(PageElement.Image(block.url, block.caption, imageHeightPx))
                is NovelBlock.Separator -> {
                    addGap()
                    elements.add(PageElement.TextLine(block.symbol, separator, cursor, cursor, lineHeightPx))
                    addGap()
                }
                else -> {
                    if (block is NovelBlock.Heading) addGap()
                    appendLines(elements, block, block.displayText(), checkActive)
                    (elements.lastOrNull() as? PageElement.TextLine)?.let { cursor = it.endChar }
                    addGap()
                }
            }
        }
        return elements
    }

    private fun appendLines(
        out: MutableList<PageElement>,
        block: NovelBlock,
        text: String,
        checkActive: () -> Unit,
    ) {
        val (cleaned, leading) = stripParagraphIndent(text)
        val isHeading = block is NovelBlock.Heading
        var offset = 0
        while (offset < cleaned.length) {
            checkActive()
            // 长段落只保留完整行，末行移到下批继续测量，避免在分块边界人为断行。
            var end = offset + minOf(8192, cleaned.length - offset)
            if (end < cleaned.length && cleaned[end].isLowSurrogate()) end--
            val part = cleaned.substring(offset, end)
            val layout = textMeasurer.measure(
                text = AnnotatedString(part),
                style = when {
                    isHeading -> headingStyle
                    offset == 0 -> paragraphStyle
                    else -> continuationStyle
                },
                constraints = constraints,
                overflow = TextOverflow.Clip,
            )
            var last = layout.lineCount - 1
            while (last >= 0 && layout.getLineStart(last) >= layout.getLineEnd(last)) last--
            if (last < 0) return
            val carry = if (end < cleaned.length && last > 0) layout.getLineStart(last) else 0
            val count = if (carry > 0) last else last + 1
            for (i in 0 until count) {
                val start = layout.getLineStart(i)
                val stop = layout.getLineEnd(i)
                if (start >= stop) continue
                val style = when {
                    isHeading -> heading
                    offset == 0 && i == 0 -> firstLine
                    else -> continuation
                }
                val extra = if (!isHeading && (i < last || end < cleaned.length)) {
                    (contentWidthPx - layout.getLineRight(i)).coerceAtLeast(0f)
                } else 0f
                // 单行 Text 的首尾留白与整段不同，固定使用设置的行高，避免页底逐段累计偏差。
                out.add(
                    PageElement.TextLine(
                        text = part.substring(start, stop).trimEnd(),
                        style = style,
                        startChar = block.originalOffset(leading + offset + start, text.length),
                        endChar = block.originalOffset(leading + offset + stop, text.length),
                        heightPx = if (isHeading) headingHeightPx else lineHeightPx,
                        justifyExtraPx = extra,
                        isQuote = block is NovelBlock.Quote,
                    ),
                )
            }
            offset = if (carry > 0) offset + carry else end
        }
    }
}

internal class ReaderPaginator(
    private val engine: ReaderLineEngine,
    private val pageHeightPx: Int,
) {
    fun paginate(elements: List<PageElement>, checkActive: () -> Unit): List<ReaderPage> {
        val pages = mutableListOf<ReaderPage>()
        val page = mutableListOf<PageElement>()
        var usedHeight = 0

        fun closePage() {
            if (page.isEmpty()) return
            if (pages.size % 32 == 0) checkActive()
            val firstText = page.firstOrNull { it is PageElement.TextLine } as? PageElement.TextLine
            val lastText = page.lastOrNull { it is PageElement.TextLine } as? PageElement.TextLine
            // 纯图片页沿用上一页末尾，避免阅读进度跳回开头并保持页锚点有序。
            val start = firstText?.startChar ?: pages.lastOrNull()?.endChar ?: 0
            pages.add(
                ReaderPage(
                    startChar = start,
                    endChar = lastText?.endChar ?: start,
                    elements = page.toList(),
                ),
            )
            page.clear()
            usedHeight = 0
        }

        for (el in elements) {
            when (el) {
                is PageElement.TextLine -> {
                    if (usedHeight + el.heightPx > pageHeightPx && page.isNotEmpty()) closePage()
                    page.add(el)
                    usedHeight += el.heightPx
                }

                is PageElement.Gap -> {
                    // 段距不落在页首，换页后若变空页则丢弃该空隙
                    if (page.isEmpty()) continue
                    if (usedHeight + el.heightPx > pageHeightPx) closePage()
                    if (page.isEmpty()) continue
                    page.add(el)
                    usedHeight += el.heightPx
                }

                is PageElement.Image -> {
                    val totalHeightPx =
                        el.heightPx + engine.imagePaddingPx + if (el.caption.isNullOrBlank()) 0 else engine.imageCaptionHeightPx
                    if (usedHeight + totalHeightPx > pageHeightPx && page.isNotEmpty()) closePage()
                    page.add(el)
                    usedHeight += totalHeightPx
                    // 图片后剩余空间不足一行时立即换页，避免页尾悬挂零散文字
                    if (usedHeight + engine.lineHeightPx > pageHeightPx) closePage()
                }
            }
        }
        closePage()
        return pages
    }
}

/** 剔除段首尾空白（含 U+3000）使缩进仅由设置控制；返回剔除的段首长度以保持全文字符偏移对齐。 */
internal fun stripParagraphIndent(text: String): Pair<String, Int> {
    val leading = text.indexOfFirst { !it.isWhitespace() }.takeIf { it >= 0 } ?: text.length
    return text.trim() to leading
}

@Composable
fun rememberReaderFontFamily(
    name: String,
    customFont: androidx.compose.ui.text.font.FontFamily? = null,
): androidx.compose.ui.text.font.FontFamily =
    remember(name, customFont) {
        when (name) {
            "custom" -> customFont ?: androidx.compose.ui.text.font.FontFamily.Serif
            "sans" -> androidx.compose.ui.text.font.FontFamily.SansSerif
            "mono" -> androidx.compose.ui.text.font.FontFamily.Monospace
            "cursive" -> androidx.compose.ui.text.font.FontFamily.Cursive
            else -> androidx.compose.ui.text.font.FontFamily.Serif
        }
    }

@Composable
fun rememberReaderTextStyle(
    fontSizeSp: Float,
    lineSpacing: Float,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    fontWeight: Int,
    indentCount: Int,
    letterSpacingEm: Float,
): TextStyle {
    val fontSize = fontSizeSp.sp
    return remember(
        fontSizeSp,
        lineSpacing,
        fontFamily,
        fontWeight,
        indentCount,
        letterSpacingEm,
    ) {
        TextStyle(
            fontSize = fontSize,
            // 行距为相对 1.6 倍基准行高的增量（-1.0..1.0）
            lineHeight = (fontSizeSp * (1.6f + lineSpacing)).sp,
            fontFamily = fontFamily,
            fontWeight = androidx.compose.ui.text.font.FontWeight(fontWeight.coerceIn(100, 900)),
            // 首行缩进按全角字宽计，并将字距计入缩进宽度以与正文对齐
            textIndent = TextIndent(
                firstLine = (fontSizeSp * indentCount * (1f + letterSpacingEm)).sp,
            ),
            letterSpacing = (fontSizeSp * letterSpacingEm).sp,
        )
    }
}

internal const val IMAGE_MAX_HEIGHT_RATIO = 0.55f
