package com.pixiv.reader.core.ranking.state

import androidx.lifecycle.viewModelScope
import com.pixiv.api.Pageable
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.RankingQuery
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.shared.resources.Res
import com.pixiv.reader.shared.resources.artwork_ranking_day
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RankingPagedViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var viewModel: TestViewModel

    private data class Page(
        override val items: List<String>,
        override val nextPageUrl: String? = null,
    ) : Pageable<String>

    private class TestViewModel : RankingPagedViewModel<String>(
        listOf(RankingModeInfo(Res.string.artwork_ranking_day, "day")), RankingBoard.ILLUST, keySelector = { it },
    ) {
        var calls = 0
        override suspend fun loadInitialFor(paged: PagedState<String>, query: RankingQuery) {
            calls++
            val key = "${query.mode}:${query.date ?: "latest"}"
            paged.loadInitial(
                fetch = { Page(listOf(key), "next:$key") },
                fetchNext = { Page(listOf(it)) },
            )
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
        viewModel = TestViewModel()
    }

    @After
    fun tearDown() {
        viewModel.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun invalidModesAndDatesCannotQueueARequestAndRepeatedSelectionSharesThePage() = runTest(dispatcher) {
        viewModel.onPageSelected("day_ai")
        viewModel.onPageSelected("week")
        viewModel.retry("day_manga")
        viewModel.selectDate("2026-02-29")
        runCurrent()
        assertEquals(null, viewModel.selectedDate.value)
        assertEquals(0, viewModel.calls)
        repeat(4) { viewModel.onPageSelected("day") }
        runCurrent()
        viewModel.onPageSelected("day")
        runCurrent()
        assertEquals(1, viewModel.calls)
        viewModel.selectDate("2024-02-29")
        viewModel.onPageSelected("day")
        runCurrent()
        assertEquals(2, viewModel.calls)
    }

    @Test
    fun `ranks keep gaps from duplicate rows on both pages and reset on refresh`() = runTest(dispatcher) {
        val page = viewModel.stateFor("day")
        page.loadInitial(
            fetch = { Page(listOf("A", "A", "B"), "next") },
            fetchNext = { Page(listOf("B", "C")) },
        )
        viewModel.loadMore("day")
        runCurrent()
        assertEquals(listOf("A", "B", "C"), page.items.value)
        assertEquals(listOf(1, 3, 5), page.ranks.value)
        viewModel.retry("day")
        runCurrent()
        assertEquals(listOf("day:latest"), page.items.value)
        assertEquals(listOf(1), page.ranks.value)
    }

    @Test
    fun `queued initial loads retain the date and state selected at invocation`() = runTest(dispatcher) {
        val latest = viewModel.stateFor("day")
        viewModel.onPageSelected("day")
        viewModel.selectDate("2026-08-01")
        val dated = viewModel.stateFor("day")
        viewModel.onPageSelected("day")
        runCurrent()

        assertEquals(listOf("day:latest"), latest.items.value)
        assertEquals(listOf("day:2026-08-01"), dated.items.value)
    }

    @Test
    fun `queued retries cannot overwrite another date cache`() = runTest(dispatcher) {
        val latest = viewModel.stateFor("day")
        viewModel.retry("day")
        viewModel.selectDate("2026-08-01")
        val dated = viewModel.stateFor("day")
        viewModel.retry("day")
        runCurrent()

        assertEquals(listOf("day:latest"), latest.items.value)
        assertEquals(listOf("day:2026-08-01"), dated.items.value)
    }

    @Test
    fun `queued loadMore advances the original date only`() = runTest(dispatcher) {
        val latest = viewModel.stateFor("day")
        viewModel.onPageSelected("day")
        runCurrent()
        viewModel.selectDate("2026-08-01")
        val dated = viewModel.stateFor("day")
        viewModel.onPageSelected("day")
        runCurrent()
        viewModel.selectDate(null)
        viewModel.loadMore("day")
        viewModel.selectDate("2026-08-01")
        runCurrent()

        assertEquals(listOf("day:latest", "next:day:latest"), latest.items.value)
        assertEquals(listOf("day:2026-08-01"), dated.items.value)
    }
}
