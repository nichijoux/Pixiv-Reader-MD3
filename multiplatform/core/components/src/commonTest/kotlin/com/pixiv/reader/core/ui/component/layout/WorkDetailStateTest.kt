package com.pixiv.reader.core.ui.component.layout

import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.common.ui.classifyWindowWidth
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.test.Test
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.Work

class WorkDetailStateTest {
    @Test fun compactUsesOriginalNavigationAndExpandedReplacesDetailWithoutNavigation() {
        val state = WorkDetailState()
        val destinations = mutableListOf<Long>()
        val compact = ListDetailLayout(390.dp, null)
        val expanded = ListDetailLayout(960.dp, null)
        state.open(7L, WorkPaneKind.ILLUST, compact.paneEnabled) { destinations += it }
        state.open(8L, WorkPaneKind.NOVEL, compact.paneEnabled) { destinations += it }
        assertNull(state.selected)

        state.open(7L, WorkPaneKind.ILLUST, expanded.paneEnabled) { destinations += it }
        assertFalse(requireNotNull(state.selected).isNovel)
        state.open(7L, WorkPaneKind.NOVEL, expanded.paneEnabled) { destinations += it }
        assertTrue(requireNotNull(state.selected).isNovel)
        assertFalse(state.matches(7L, isNovel = false))
        assertTrue(state.matches(7L, isNovel = true))
        state.open(9L, WorkPaneKind.NOVEL, expanded.paneEnabled) { destinations += it }
        assertFalse(state.matches(7L, isNovel = true))
        assertEquals(9L, state.selected?.id)
        assertEquals(listOf(7L, 8L), destinations)
    }

    @Test fun reselectingTheOriginalCardResetsInPaneBrowsingButAppendingRowsDoesNot() {
        val state = WorkDetailState()
        state.open(12L, WorkPaneKind.ILLUST, true) { error("unexpected navigation") }
        val first = requireNotNull(state.selected)
        state.closeIfMissing(setOf(12L, 13L))
        assertSame(first, state.selected)
        state.open(12L, WorkPaneKind.ILLUST, true) { error("unexpected navigation") }
        assertNotSame(first, state.selected)
        assertEquals(first.id, state.selected?.id)
        state.closeIfMissing(setOf(13L))
        assertNull(state.selected)
    }

    @Test fun restoringASplitSelectionInANarrowWindowShowsOnlyDetailUntilClosed() {
        val state = WorkDetailState()
        state.open(87L, WorkPaneKind.NOVEL, true) { error("unexpected navigation") }
        val restored = with(WorkDetailState.Saver) {
            val scope = SaverScope { true }
            requireNotNull(restore(requireNotNull(scope.save(state))))
        }
        assertEquals(87L, restored.selected?.id)
        assertTrue(requireNotNull(restored.selected).isNovel)
        val narrow = ListDetailLayout(490.dp, restored.selected)
        assertFalse(narrow.showList)
        assertTrue(narrow.showDetail)
        restored.close()
        assertTrue(ListDetailLayout(490.dp, restored.selected).showList)
    }

    @Test fun novelSeriesAndArtWithEqualIdsRestoreAndBackOneAtATime() {
        val state = WorkDetailState()
        state.open(7, WorkPaneKind.ILLUST, true) { error("unexpected route") }
        state.push(7, WorkPaneKind.NOVEL)
        state.push(7, WorkPaneKind.SERIES)
        state.push(7, WorkPaneKind.SERIES)
        state.push(0, WorkPaneKind.NOVEL)
        assertFalse(state.matches(7, false))
        val restored = with(WorkDetailState.Saver) {
            requireNotNull(restore(requireNotNull(SaverScope { true }.save(state))))
        }
        for (width in listOf(599, 600, 839, 840, 839, 600, 599, 840)) {
            val size = classifyWindowWidth(width)
            val remaining = width - if (size == WindowSizeClass.Compact) 0 else 96
            val panes = ListDetailLayout(remaining.dp, restored.selected)
            assertTrue(panes.showDetail)
            assertEquals(width >= 839, panes.showList)
            assertEquals(WorkPaneKind.SERIES, restored.selected?.kind)
        }
        restored.back()
        assertTrue(restored.matches(7, true))
        restored.back()
        assertTrue(restored.matches(7, false))
        restored.back()
        assertNull(restored.selected)
        assertTrue(ListDetailLayout(599.dp, restored.selected).showList)
        val old = requireNotNull(WorkDetailState.Saver.restore(listOf(3L, false)))
        assertTrue(old.matches(3, false))
        assertNull(WorkDetailState.Saver.restore(listOf(3L, false, 4L, "bad")))
    }

    @Test fun openingAnotherListItemDiscardsThePreviousChainAndCloseClearsAllLevels() {
        val state = PaneSelection<String>()
        state.open("book:1", true) { error("unexpected route") }
        state.push("series:1")
        state.open("art:1", true) { error("unexpected route") }
        state.back()
        assertNull(state.selected)
        state.replace("book:1")
        state.push("series:2")
        state.close()
        state.back()
        assertNull(state.selected)
    }

    @Test fun profilePreviewsNovelSeriesButNavigatesToMangaAndKeepsTheSourcePane() {
        val shown = mutableListOf<Destination>()
        val pages = PageActions { shown += it }
        val pane = WorkDetailState()
        val series = Work(7, Kind.SERIES, "fixture", Creator(1, ""), novelSeries = true)
        pane.openWork(series, true, pages, true)
        pane.push(7, WorkPaneKind.NOVEL)
        pane.back()
        assertEquals(WorkPaneKind.SERIES, pane.selected?.kind)
        pane.openWork(series.copy(novelSeries = false), true, pages, true)
        assertEquals(Destination.Listing(Query(Feed.MANGA_SERIES, id = 7)), shown.single())
        assertEquals(WorkPaneKind.SERIES, pane.selected?.kind)
    }

    @Test fun invalidOrIncompleteSavedSelectionNeverStartsADetailRequest() {
        val saver = WorkDetailState.Saver
        assertNull(saver.restore(emptyList<Any>()))
        assertNull(saver.restore(listOf(1L)))
        assertNull(saver.restore(listOf(-5L, true)))
        val state = WorkDetailState()
        state.open(0L, WorkPaneKind.ILLUST, true) { error("unexpected navigation") }
        assertNull(state.selected)
    }
}
