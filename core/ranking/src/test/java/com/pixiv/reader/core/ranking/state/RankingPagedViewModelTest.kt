package com.pixiv.reader.core.ranking.state

import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.shared.Page
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.RankingQuery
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

    private class TestViewModel : RankingPagedViewModel<String>(
        listOf(RankingModeInfo(Res.string.artwork_ranking_day, "day")), RankingBoard.ILLUST, keySelector = { it },
    ) {
        var calls = 0
        override suspend fun fetch(query: RankingQuery, cursor: String?): Page<String> {
            if (cursor != null) return Page(listOf(cursor))
            calls++
            val key = "${query.mode}:${query.date ?: "latest"}"
            return Page(listOf(key), "next:$key")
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
        viewModel.session.select("day_ai")
        viewModel.session.select("week")
        viewModel.session.retry("day_manga")
        viewModel.session.selectDate("2026-02-29")
        runCurrent()
        assertEquals(null, viewModel.selectedDate.value)
        assertEquals(0, viewModel.calls)
        repeat(4) { viewModel.session.select("day") }
        runCurrent()
        viewModel.session.select("day")
        runCurrent()
        assertEquals(1, viewModel.calls)
        viewModel.session.selectDate("2024-02-29")
        viewModel.session.select("day")
        runCurrent()
        assertEquals(2, viewModel.calls)
    }

    @Test
    fun `ranks keep gaps from duplicate rows on both pages and reset on refresh`() = runTest(dispatcher) {
        val page = viewModel.session.pageFor("day")
        page.first(
            fetch = { PageBatch(listOf("A", "A", "B"), "next") },
            fetchNext = { PageBatch(listOf("B", "C"), null) },
        )
        viewModel.session.more("day")
        runCurrent()
        assertEquals(listOf("A", "B", "C"), page.items.value)
        assertEquals(listOf(1, 3, 5), page.state.value.ranks)
        viewModel.session.retry("day")
        runCurrent()
        assertEquals(listOf("day:latest"), page.items.value)
        assertEquals(listOf(1), page.state.value.ranks)
    }

    @Test
    fun `queued initial loads retain the date and state selected at invocation`() = runTest(dispatcher) {
        val latest = viewModel.session.pageFor("day")
        viewModel.session.select("day")
        viewModel.session.selectDate("2026-08-01")
        val dated = viewModel.session.pageFor("day")
        viewModel.session.select("day")
        runCurrent()

        assertEquals(listOf("day:latest"), latest.items.value)
        assertEquals(listOf("day:2026-08-01"), dated.items.value)
    }

    @Test
    fun `queued retries cannot overwrite another date cache`() = runTest(dispatcher) {
        val latest = viewModel.session.pageFor("day")
        viewModel.session.retry("day")
        viewModel.session.selectDate("2026-08-01")
        val dated = viewModel.session.pageFor("day")
        viewModel.session.retry("day")
        runCurrent()

        assertEquals(listOf("day:latest"), latest.items.value)
        assertEquals(listOf("day:2026-08-01"), dated.items.value)
    }

    @Test
    fun `queued loadMore advances the original date only`() = runTest(dispatcher) {
        val latest = viewModel.session.pageFor("day")
        viewModel.session.select("day")
        runCurrent()
        viewModel.session.selectDate("2026-08-01")
        val dated = viewModel.session.pageFor("day")
        viewModel.session.select("day")
        runCurrent()
        viewModel.session.selectDate(null)
        viewModel.session.more("day")
        viewModel.session.selectDate("2026-08-01")
        runCurrent()

        assertEquals(listOf("day:latest", "next:day:latest"), latest.items.value)
        assertEquals(listOf("day:2026-08-01"), dated.items.value)
    }
}
