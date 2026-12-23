package com.pixiv.reader.feature.reader.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.state.IMAGE_MAX_HEIGHT_RATIO
import com.pixiv.reader.feature.reader.state.ReaderLineEngine
import com.pixiv.reader.feature.reader.state.ReaderPaginator
import com.pixiv.reader.feature.reader.state.ReaderSpread
import com.pixiv.reader.feature.reader.state.buildSpreads
import com.pixiv.reader.feature.reader.state.displayText
import com.pixiv.reader.feature.reader.state.originalOffset
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal class ChapterLayout(
    val complete: Boolean,
    val spreads: List<ReaderSpread> = emptyList(),
    val items: List<ScrollItem> = emptyList(),
)

internal fun initialReadingWindow(document: NovelDocument, anchor: Int): List<NovelBlock>? {
    val blocks = document.blocks
    if (blocks.isEmpty() || (document.textLength < 24_000 && blocks.size < 512)) return null
    val offset = anchor.coerceIn(0, document.textLength)
    val center = if (offset == 0) 0 else blocks.indexOfFirst { it.endChar > offset }
        .takeIf { it >= 0 } ?: blocks.lastIndex
    val block = blocks[center]
    val sourceLength = block.endChar - block.startChar
    if (sourceLength > 8192 && block.isTextBlock) {
        val text = block.displayText()
        val local = (offset - block.startChar).coerceIn(0, sourceLength)
        val anchorInText = (local.toLong() * text.length / sourceLength).toInt()
        var start = (anchorInText - 2048).coerceIn(0, (text.length - 8192).coerceAtLeast(0))
        if (start > 0 && text[start].isLowSurrogate()) start--
        var end = start + minOf(8192, text.length - start)
        if (end < text.length && text[end].isLowSurrogate()) end--
        val part = text.substring(start, end)
        val from = block.originalOffset(start, text.length)
        val until = block.originalOffset(end, text.length)
        return listOf(when (block) {
            is NovelBlock.Paragraph -> NovelBlock.Paragraph(part, from, until)
            is NovelBlock.Heading -> NovelBlock.Heading(part, block.level, from, until)
            is NovelBlock.Quote -> NovelBlock.Quote(part, from, until)
            else -> return null
        })
    }
    var from = center
    var until = center + 1
    while (from > 0 && center - from < 96) {
        val previous = blocks[from - 1]
        if (previous.isTextBlock && offset - previous.startChar > 4096) break
        from--
    }
    while (until < blocks.size && until - center < 192) {
        val next = blocks[until]
        if (next.isTextBlock && next.endChar - offset > 8192) break
        until++
    }
    return if (from == 0 && until == blocks.size) null else blocks.subList(from, until)
}

@Composable
internal fun rememberChapterLayout(
    document: NovelDocument,
    anchor: Int,
    style: TextStyle,
    paragraphSpacing: Float,
    contentWidth: Dp,
    pageHeight: Dp,
    columns: Int,
    scrolling: Boolean,
    fixedWidth: Boolean = false,
    onFailure: (Exception) -> Unit = {},
): ChapterLayout? {
    val reportFailure by rememberUpdatedState(onFailure)
    val resolver = LocalFontFamilyResolver.current
    val direction = LocalLayoutDirection.current
    val density = LocalDensity.current
    val width = with(density) { contentWidth.roundToPx() }.coerceAtLeast(1)
    val height = if (scrolling) 0 else with(density) { pageHeight.roundToPx() }.coerceAtLeast(1)
    val spacing = with(density) { (style.fontSize.toPx() * paragraphSpacing).roundToInt() }
    var result by remember(document.fullText, columns, scrolling) { mutableStateOf<ChapterLayout?>(null) }

    // 字符锚点仅用于新排版的首屏，翻页或更换配色不能重启排版。
    LaunchedEffect(document, style, width, height, spacing, columns, density, direction, resolver, fixedWidth) {
        if (result != null) delay(70)
        val imageHeight = (width * 0.75f).roundToInt()
            .coerceAtMost(if (scrolling) Int.MAX_VALUE else (height * IMAGE_MAX_HEIGHT_RATIO).roundToInt())
            .coerceAtLeast(1)
        val engine = ReaderLineEngine(
            TextMeasurer(resolver, density, direction),
            style, density, width, with(density) { style.lineHeight.roundToPx() }.coerceAtLeast(1),
            imageHeight, spacing, fixedWidth,
        )
        val paginator = ReaderPaginator(engine, height)
        suspend fun measure(blocks: List<NovelBlock>, complete: Boolean) = withContext(Dispatchers.Default) {
            val checkActive = { ensureActive() }
            val elements = engine.buildElements(blocks, checkActive)
            if (scrolling) {
                ChapterLayout(complete, items = buildScrollItems(elements))
            } else {
                ChapterLayout(complete, spreads = buildSpreads(paginator.paginate(elements, checkActive), columns))
            }
        }
        try {
            val window = withContext(Dispatchers.Default) { initialReadingWindow(document, anchor) }
            if (window != null) result = measure(window, complete = false)
            result = measure(document.blocks, complete = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reportFailure(e)
            result = ChapterLayout(complete = true)
        }
    }
    return result
}
