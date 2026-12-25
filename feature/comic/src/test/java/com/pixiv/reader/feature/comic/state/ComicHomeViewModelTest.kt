package com.pixiv.reader.feature.comic.state

import com.pixiv.api.model.ComicLabels
import com.pixiv.api.model.ComicLabelsResponse
import com.pixiv.api.model.ComicRanking
import com.pixiv.api.model.ComicRankingResponse
import com.pixiv.api.model.ComicTopPage
import com.pixiv.api.model.ComicTopResponse
import com.pixiv.api.model.ComicWorkSummary
import com.pixiv.api.network.ComicApi
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.network.comic.ComicRepository
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ComicHomeViewModelTest {
    @Test
    fun `刷新中切榜后旧请求不阻塞新榜也不覆盖新榜错误态`() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        try {
            val weekly = ComicRankingResponse(ComicRanking(listOf(ComicWorkSummary(1L))))
            val delayed = CompletableDeferred<ComicRankingResponse>()
            val api = object : ComicApi {
                var weeklyCalls = 0
                override suspend fun top() = ComicTopResponse(ComicTopPage())
                override suspend fun weeklyRankingLabels() = ComicLabelsResponse(ComicLabels(listOf("A")))
                override suspend fun weeklyRanking(label: String) = if (++weeklyCalls == 1) weekly else delayed.await()
                override suspend fun popularityRanking(label: String): ComicRankingResponse = throw IOException()
                override suspend fun work(workId: Long) = error("unexpected")
                override suspend fun episodes(workId: Long, order: String) = error("unexpected")
                override suspend fun searchWorks(keyword: String, page: Int) = error("unexpected")
                override suspend fun readEpisode(episodeId: Long, time: String, hash: String) = error("unexpected")
            }
            val vm = ComicHomeViewModel(ComicRepository(api, OkHttpClient())).home
            runCurrent()
            vm.refreshRanking()
            runCurrent()
            assertTrue(vm.rankingRefreshing.value)
            assertTrue(vm.ranking.value.loadState is LoadState.Content)
            vm.selectRankingMode(ComicRankingMode.POPULARITY)
            assertFalse(vm.rankingRefreshing.value)
            assertEquals(LoadState.Loading, vm.ranking.value.loadState)
            runCurrent()
            assertTrue(vm.ranking.value.loadState is LoadState.Error)
            delayed.complete(weekly)
            runCurrent()
            assertEquals(ComicRankingMode.POPULARITY, vm.ranking.value.selectedMode)
            assertTrue(vm.ranking.value.loadState is LoadState.Error)
        } finally {
            Dispatchers.resetMain()
        }
    }
}
