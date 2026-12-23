package com.pixiv.reader.feature.reader.ui

import com.pixiv.reader.feature.reader.state.ReaderPage
import com.pixiv.reader.feature.reader.state.buildSpreads
import kotlin.test.Test
import kotlin.test.assertEquals

class ReaderPaperStateTest {
    private val pages = listOf(0, 20, 50, 70, 85, 100).zipWithNext { start, end ->
        ReaderPage(start, end, emptyList())
    }

    @Test
    fun singleAndDoublePageSeekUseTheCurrentSpreadAndClampEnds() {
        val state = ReaderPaperState()
        state.bind(ChapterLayout(true, buildSpreads(pages, 1)))
        assertEquals(20, state.seekTarget(0.3f, 100))
        assertEquals(85, state.seekTarget(1f, 100))
        state.bind(ChapterLayout(true, buildSpreads(pages, 2)))
        assertEquals(0, state.seekTarget(-0.5f, 100))
        assertEquals(0, state.seekTarget(0.3f, 100))
        assertEquals(50, state.seekTarget(0.5f, 100))
        assertEquals(85, state.seekTarget(1.5f, 100))
    }

    @Test
    fun initialWindowCannotReportWholeBookProgressOrOverrideACharacterJump() {
        val state = ReaderPaperState()
        state.bind(ChapterLayout(false, buildSpreads(pages, 1)))
        state.reportPage(2, 5)
        assertEquals(0 to 0, state.pageInfo)
        assertEquals(47, state.seekTarget(0.47f, 100))
        state.bind(ChapterLayout(true, buildSpreads(pages, 1)))
        state.reportPage(2, 5)
        assertEquals(2 to 5, state.pageInfo)
        assertEquals(50, state.seekTarget(0.47f, 100))
    }

    @Test
    fun switchingToScrollAndDisposingReleasePreviousTurnHandlers() {
        val state = ReaderPaperState()
        var page = 0
        state.bind(ChapterLayout(true, buildSpreads(pages, 2)))
        state.bindTurns({ page-- }, { page++ })
        state.nextPage()
        assertEquals(1, page)
        state.bind(ChapterLayout(true))
        state.previousPage()
        assertEquals(1, page)
        assertEquals(50, state.seekTarget(0.5f, 100))
        state.bindTurns({ page-- }, { page++ })
        state.previousPage()
        assertEquals(0, page)
        state.bind(null)
        state.nextPage()
        assertEquals(0, page)
        assertEquals(0 to 0, state.pageInfo)
    }
}
