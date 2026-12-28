package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.detailPage
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class SearchSessionTest {
    @Test
    fun tagKeepsTheRequestedTypeAndOpeningAWorkLeavesTheSearchIntact() = runBlocking {
        val opened = mutableListOf<Destination>()
        val pages = PageActions { opened += it }
        val terms = mutableListOf<String>()
        val session = SearchSession<String>(
            launch = { task -> launch { task() } }, premium = false, dateRange = { null },
            parseLink = PixivUrlParser::parse, suggest = { emptyList() },
            source = { error("偏好恢复前不能请求网络") }, record = { terms += it },
        )
        session.submitInput(pages, " pixiv://tag/sky ", SearchType.NOVEL)
        session.submitInput(pages, "pixiv://illust/8", SearchType.ILLUST)
        assertEquals(listOf("sky"), terms)
        assertEquals(SearchType.NOVEL, session.type.value)
        assertEquals("sky", session.input.value.submitted)
        assertEquals(listOf(detailPage(8, Kind.ILLUST)), opened)
    }

    @Test
    fun sameWordRetriesOnlySelectedTabAndFiltersKeepUserResults() = runBlocking {
        val calls = mutableListOf<Pair<SearchType, String>>()
        val pages = SearchType.entries.associateWith { PageController<String>() }
        val session = SearchSession(
            launch = { task -> launch(start = CoroutineStart.UNDISPATCHED) { task() } },
            premium = false, dateRange = { null }, parseLink = { null }, suggest = { emptyList() },
            source = { plan ->
                val page = pages.getValue(plan.type)
                SearchPage(page) {
                    calls += plan.type to plan.rawWord
                    page.first({ PageBatch(listOf(plan.rawWord), null) }, { error("没有续页") })
                }
            },
        )
        session.submit("sky")
        session.prefetch(SearchType.USER)
        assertEquals(0, calls.size)
        session.restore(SearchFilters())
        val results = pages.getValue(SearchType.ILLUST).state.value
        val submitted = session.submittedSearch.value
        val requests = calls.toList()
        for (draft in listOf("n", "ne", "new")) {
            session.edit(draft)
            assertEquals(draft, session.input.value.draft)
            assertSame(submitted, session.submittedSearch.value)
            assertSame(results, pages.getValue(SearchType.ILLUST).state.value)
            assertEquals(requests, calls)
        }
        session.select(SearchType.USER)
        assertEquals("sky", session.submittedSearch.value?.keyword)
        session.applyFilters(SearchFilters(sort = "date_desc"))
        assertEquals(2, calls.size)
        session.select(SearchType.ILLUST)
        session.startSelection()
        session.submit(" sky ")
        assertNull(session.selection.value)
        session.select(SearchType.USER)
        assertEquals(listOf(SearchType.ILLUST, SearchType.USER, SearchType.ILLUST, SearchType.ILLUST), calls.map { it.first })
        assertEquals(listOf("sky"), pages.getValue(SearchType.USER).state.value.items)
        session.clear()
        assertEquals(emptyList<String>(), pages.getValue(SearchType.USER).state.value.items)
    }
}
