package com.pixiv.reader.feature.reader.ui

import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.ReaderDualPageMode
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.feature.reader.state.ReaderPage
import com.pixiv.reader.feature.reader.state.ReaderPrefsState
import com.pixiv.reader.feature.reader.state.ReaderProgress
import com.pixiv.reader.feature.reader.state.buildSpreads
import com.pixiv.reader.feature.reader.state.indexForChar
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.Test

class ReaderWorkspaceTest {
    private val paged = ReaderPrefsState(pageMode = ReaderPageMode.PAGINATE)

    private fun layout(
        width: Int,
        height: Int = 720,
        prefs: ReaderPrefsState = paged,
        fontScale: Float = 1f,
    ) = Density(2f, fontScale).readerLayout(width.dp, height.dp, prefs)

    @Test fun narrowLandscapeAndSplitWindowsKeepOnePageEvenWhenForced() {
        for (mode in listOf(ReaderPageMode.PAGINATE, ReaderPageMode.SIMULATION)) {
            for (dual in ReaderDualPageMode.entries) {
                val prefs = paged.copy(pageMode = mode, dualPageMode = dual)
                assertEquals(1, layout(540, 320, prefs).columns)
                assertEquals(1, layout(600, 960, prefs).columns)
            }
        }
        assertEquals(1, layout(640, 360).columns)
        assertEquals(2, layout(640, 360, paged.copy(dualPageMode = ReaderDualPageMode.ALWAYS)).columns)
    }

    @Test fun lineBudgetIncludesMarginsTextScaleAndLetterSpacing() {
        // 2 * (24 + 18 * 17 + 24) = 708 dp
        assertEquals(1, layout(707).columns)
        assertEquals(2, layout(708).columns)
        assertEquals(2, layout(840).columns)
        assertEquals(1, layout(840, prefs = paged.copy(fontSize = 24f)).columns)
        assertEquals(1, layout(840, fontScale = 1.5f).columns)
        assertEquals(1, layout(740, prefs = paged.copy(letterSpacing = 0.1f)).columns)
        assertEquals(2, layout(1280, prefs = paged.copy(pageMode = ReaderPageMode.SIMULATION)).columns)
        val density = Density(2f, 1f)
        assertEquals(306.dp, density.readerTextWidth(1417, 2))
        assertEquals(0.5.dp, density.readerTextWidth(1, 1))
    }

    @Test fun scrollingAndDisabledDualStayCenteredAndLandscapeUsesReadingArea() {
        val scroll = layout(1600, prefs = ReaderPrefsState())
        assertEquals(1, scroll.columns)
        assertEquals(760.dp, scroll.maxPaperWidth)
        assertEquals(1, layout(1280, prefs = paged.copy(dualPageMode = ReaderDualPageMode.OFF)).columns)
        val horizontal = paged.copy(dualPageMode = ReaderDualPageMode.LANDSCAPE)
        assertEquals(1, layout(800, 1200, horizontal).columns)
        assertEquals(2, layout(1150, 850, horizontal).columns)
        assertEquals(1520.dp, layout(1150, 850, horizontal).maxPaperWidth)
    }

    @Test fun toolbarPanelsLeaveTheFullWindowAvailableForReading() {
        assertEquals(2, layout(839).columns)
        assertEquals(2, layout(900, 400).columns)
        assertEquals(2, layout(840, 480).columns)
        assertEquals(760.dp, layout(1280, prefs = ReaderPrefsState()).maxPaperWidth)
        for (mode in listOf(ReaderPageMode.PAGINATE, ReaderPageMode.SIMULATION)) {
            for (width in listOf(840, 980, 1280)) {
                val window = layout(width, prefs = paged.copy(pageMode = mode))
                assertEquals(2, window.columns)
                assertEquals((width / 2 - 48).dp, Density(2f).readerTextWidth(width * 2, window.columns))
                assertEquals(1520.dp, window.maxPaperWidth)
            }
        }
    }

    @Test fun reflowAcrossLastSpreadDoesNotWriteProgressOrLoseTheOriginalCharacter() {
        val document = NovelDocument(emptyList(), "文".repeat(1000))
        val progress = ReaderProgress()
        progress.update(document, 783, atEnd = false)
        val anchor = ReaderAnchor(progress.restoreOffset)
        val writes = mutableListOf<Int>()
        val closed = layout(980)
        val wide = layout(1150, 850, paged.copy(dualPageMode = ReaderDualPageMode.LANDSCAPE))
        repeat(3) {
            for (window in listOf(closed, wide, layout(540, 320), layout(980))) {
                val size = if (window.columns == 1) 350 else 220
                val pages = (0 until 1000 step size).map {
                    ReaderPage(it, minOf(it + size, 1000), emptyList())
                }
                val spreads = buildSpreads(pages, window.columns)
                val index = spreads.indexForChar(anchor.offset)
                val visible = spreads[index]
                assertTrue(783 in visible.startChar until visible.endChar)
                anchor.placed(null) {
                    writes.add(it)
                    progress.update(document, it, index == spreads.lastIndex)
                }
            }
        }
        assertEquals(closed, layout(980))
        assertTrue(writes.isEmpty())
        assertEquals(783, progress.restoreOffset)
        assertEquals(783, anchor.offset)
        anchor.placed(437) { writes.add(it) }
        anchor.placed(null) { writes.add(it) }
        assertEquals(listOf(437), writes)
        assertEquals(437, anchor.offset)
    }
}
