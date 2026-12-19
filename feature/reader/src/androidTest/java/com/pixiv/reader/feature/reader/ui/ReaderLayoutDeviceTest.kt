package com.pixiv.reader.feature.reader.ui

import android.os.Looper
import android.util.Log
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.createFontFamilyResolver
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.data.NovelTextSearch
import com.pixiv.reader.feature.reader.state.PageElement
import com.pixiv.reader.feature.reader.state.ReaderDocumentConverter
import com.pixiv.reader.feature.reader.state.ReaderLineEngine
import com.pixiv.reader.feature.reader.state.ReaderPage
import com.pixiv.reader.feature.reader.state.ReaderPaginator
import com.pixiv.reader.feature.reader.state.buildSpreads
import com.pixiv.reader.feature.reader.state.spreadIndexForChar
import kotlin.system.measureTimeMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ReaderLayoutDeviceTest {
    private fun engine(): ReaderLineEngine {
        val resolver = createFontFamilyResolver(InstrumentationRegistry.getInstrumentation().targetContext)
        val density = Density(1f)
        return ReaderLineEngine(
            TextMeasurer(resolver, density, LayoutDirection.Ltr),
            TextStyle(fontSize = 18.sp, lineHeight = 28.sp, textIndent = TextIndent(36.sp)),
            density, contentWidthPx = 360, lineHeightPx = 28, imageHeightPx = 200, paragraphSpacingPx = 8,
        )
    }

    @Test
    fun longDocumentSearchMatchesTheOriginalOffsets() = runBlocking<Unit>(Dispatchers.Default) {
        val text = "一二三四五六七八九十".repeat(100_000) + "一五"
        val query = "一五"
        val before = LongArray(5)
        val after = LongArray(5)
        repeat(6) { run ->
            val index = (run - 1).coerceAtLeast(0)
            before[index] = measureTimeMillis { assertEquals(1_000_000, text.indexOf(query, ignoreCase = true)) }
            after[index] = measureTimeMillis { assertEquals(listOf(1_000_000), NovelTextSearch.search(text, query)) }
        }
        Log.i("ReaderLayoutTest", "searchChars=${text.length} oldMs=${before.sorted()[2]} newMs=${after.sorted()[2]}")
    }

    @Test
    fun nativeConversionChangesCharactersAndKeepsSourceAnchors() = runBlocking<Unit>(Dispatchers.Default) {
        val converter = ReaderDocumentConverter(InstrumentationRegistry.getInstrumentation().targetContext)
        val blocks = mutableListOf<NovelBlock>()
        val text = buildString {
            repeat(256) { index ->
                val line = "汉字转换第$index 段。"
                blocks.add(NovelBlock.Paragraph(line, length, length + line.length))
                appendLine(line)
            }
        }
        val document = NovelDocument(blocks, text)
        lateinit var converted: NovelDocument
        val elapsed = measureTimeMillis { converted = converter.convert(document, 1) }
        assertEquals(text, converted.fullText)
        assertEquals(256, converted.blocks.size)
        converted.blocks.forEachIndexed { index, block ->
            assertEquals("漢字轉換第$index 段。", (block as NovelBlock.Paragraph).text)
            assertEquals(blocks[index].startChar, block.startChar)
            assertEquals(blocks[index].endChar, block.endChar)
        }
        assertEquals(blocks, converter.convert(converted, 2).blocks)
        Log.i("ReaderLayoutTest", "convertBlocks=256 convertMs=$elapsed")
    }

    @Test
    fun oversizedParagraphPreservesEveryCharacterAndOnlyIndentsOnce() = runBlocking(Dispatchers.Default) {
        assertFalse(Looper.myLooper() == Looper.getMainLooper())
        val text = "长段中英混排😊AbC".repeat(3500)
        val block = NovelBlock.Quote(text, 27, 27 + text.length)
        val engine = engine()
        val elements = engine.buildElements(listOf(block)) {}
        val lines = elements.filterIsInstance<PageElement.TextLine>()
        assertEquals(text, lines.joinToString("") { it.text })
        assertEquals(27, lines.first().startChar)
        assertEquals(block.endChar, lines.last().endChar)
        assertTrue(lines.all { it.isQuote && !it.text.first().isLowSurrogate() && !it.text.last().isHighSurrogate() })
        assertNotNull(lines.first().style.textIndent)
        for (index in 1 until lines.size) {
            assertNull(lines[index].style.textIndent)
            assertEquals(lines[index - 1].endChar, lines[index].startChar)
        }
        var checks = 0
        assertThrows(CancellationException::class.java) {
            engine.buildElements(listOf(block)) { if (++checks == 3) throw CancellationException() }
        }
        Unit
    }

    @Test
    fun previewAndFullLayoutCoverSameAnchorInAllModes() = runBlocking(Dispatchers.Default) {
        val blocks = mutableListOf<NovelBlock>()
        val fullText = buildString {
            repeat(1600) { index ->
                val text = "第$index 段，保持原文位置。".repeat(5)
                blocks.add(NovelBlock.Paragraph(text, length, length + text.length))
                appendLine(text)
                if (index % 80 == 0) blocks.add(NovelBlock.Image("image_$index"))
            }
        }
        val document = NovelDocument(blocks, fullText)
        val anchor = document.textLength / 2
        val engine = engine()
        val paginator = ReaderPaginator(engine, 640)
        fun measure(blocks: List<NovelBlock>): Long {
            lateinit var elements: List<PageElement>
            lateinit var pages: List<ReaderPage>
            val elapsed = measureTimeMillis {
                elements = engine.buildElements(blocks) {}
                pages = paginator.paginate(elements) {}
            }
            for (columns in 1..2) {
                val spreads = buildSpreads(pages, columns)
                val spread = spreads[spreads.spreadIndexForChar(anchor)]
                assertTrue(anchor in spread.startChar until spread.endChar)
            }
            val items = buildScrollItems(elements)
            val item = items[items.scrollIndexForChar(anchor)]
            assertTrue(anchor in item.anchorStart until item.anchorEnd)
            return elapsed
        }
        engine.buildElements(blocks.take(10)) {}
        val preview = measure(checkNotNull(initialReadingWindow(document, anchor)))
        val full = measure(document.blocks)
        Log.i("ReaderLayoutTest", "chars=${fullText.length} previewMs=$preview fullMs=$full")
        Unit
    }
}
