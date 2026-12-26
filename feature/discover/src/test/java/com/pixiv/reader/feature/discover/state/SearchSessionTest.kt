package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchSessionTest {
    @Test
    fun sameWordRetriesOnlySelectedTabAndFiltersKeepUserResults() = runBlocking {
        val calls = mutableListOf<Pair<SearchType, String>>()
        val pages = SearchType.entries.associateWith { PageController<String>() }
        val session = SearchSession(
            launch = { task -> launch(start = CoroutineStart.UNDISPATCHED) { task() } },
            premium = false, dateRange = { null }, isLink = { false }, suggest = { emptyList() },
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
        session.edit("new")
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
