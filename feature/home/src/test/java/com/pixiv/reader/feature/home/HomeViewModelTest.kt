package com.pixiv.reader.feature.home

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.api.model.IllustResponse
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.data.HomeFeedSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val restores = mutableListOf<HomeTab>()
    private val requests = mutableListOf<HomeTab>()
    private val cursors = mutableListOf<String>()
    private val messages = mutableListOf<UiMessage>()
    private var snapshot: suspend (HomeTab) -> Pair<List<Illust>, String?>? = { null }
    private var firstPage: suspend (HomeTab) -> IllustResponse = { IllustResponse() }
    private var tagSnapshot: suspend () -> List<TrendingTag>? = { null }
    private var tags: suspend () -> List<TrendingTag> = { emptyList() }
    private val saved = mutableMapOf<Pair<HomeTab, FeedFilter>, Pair<List<Illust>, String?>>()
    private val source = object : HomeFeedSource {
        override suspend fun restoreHome(feed: HomeTab, rules: FeedFilter): Pair<List<Illust>, String?>? {
            restores += feed
            return snapshot(feed) ?: saved[feed to rules]
        }

        override suspend fun saveHome(feed: HomeTab, rules: FeedFilter, items: List<Illust>, nextUrl: String?) {
            saved[feed to rules] = items to nextUrl
        }

        override suspend fun home(feed: HomeTab): IllustResponse {
            requests += feed
            return firstPage(feed)
        }

        override suspend fun nextIllusts(url: String): IllustResponse {
            cursors += url
            return IllustResponse(listOf(Illust(3)))
        }

        override suspend fun restoreTags() = tagSnapshot()
        override suspend fun trendingTags() = tags()
    }
    private lateinit var vm: HomeViewModel

    private fun start(filters: Flow<FeedFilter> = flowOf(FeedFilter())) {
        Dispatchers.setMain(dispatcher)
        vm = HomeViewModel(source, filters) { _, _, _ -> error("不应触发收藏") }
        vm.viewModelScope.launch { vm.message.toList(messages) }
    }

    @After
    fun tearDown() {
        if (::vm.isInitialized) vm.viewModelScope.cancel()
        Dispatchers.resetMain()
    }

    @Test
    fun firstSnapshotWaitsForRealFiltersAndSavesTheVisiblePageWithItsCursor() = runTest(dispatcher) {
        val filters = MutableSharedFlow<FeedFilter>()
        val strict = FeedFilter(ContentFilterConfig(true, true))
        val hidden = Illust(1, x_restrict = 1)
        val delayed = CompletableDeferred<Unit>()
        snapshot = { listOf(hidden, Illust(2), Illust(2)) to "cache" }
        firstPage = { delayed.await(); IllustResponse(listOf(hidden), "a") }
        start(filters)
        runCurrent()
        assertTrue(restores.isEmpty())
        assertTrue(requests.isEmpty())
        filters.emit(strict)
        runCurrent()
        assertEquals(listOf(Illust(2)), vm.recommendPaged.items.value)
        delayed.complete(Unit)
        runCurrent()
        assertEquals(listOf("a"), cursors)
        assertEquals(listOf(Illust(3)) to null, saved[HomeTab.RECOMMEND to strict])
        assertEquals(listOf(Illust(3)), vm.recommendPaged.items.value)
        filters.emit(strict.copy(language = NovelLanguageFilter.JAPANESE))
        runCurrent()
        assertEquals(listOf(HomeTab.RECOMMEND), requests)
    }

    @Test
    fun filterChangeInvalidatesAlreadyVisibleRowsAndLateRequests() = runTest(dispatcher) {
        val filters = MutableStateFlow(FeedFilter())
        val late = CompletableDeferred<Unit>()
        firstPage = {
            if (requests.size == 1) withContext(NonCancellable) { late.await(); IllustResponse(listOf(Illust(1)), "old") }
            else IllustResponse(listOf(Illust(2), Illust(3, x_restrict = 1)), "new")
        }
        start(filters)
        runCurrent()
        val strict = FeedFilter(ContentFilterConfig(hideR18 = true))
        filters.value = strict
        runCurrent()
        assertEquals(listOf(Illust(2)), vm.recommendPaged.items.value)
        late.complete(Unit)
        runCurrent()
        assertEquals(mapOf((HomeTab.RECOMMEND to strict) to (listOf(Illust(2)) to "new")), saved)
        firstPage = { error("offline") }
        filters.value = FeedFilter()
        runCurrent()
        assertTrue(vm.recommendPaged.items.value.isEmpty())
        assertFalse(vm.recommendPaged.hasMore.value)
        assertEquals("offline", vm.recommendPaged.error.value)
    }

    @Test
    fun recommendationWaitsOnlyForItsOwnSnapshotAndFollowLoadsOnceOnSelection() = runTest(dispatcher) {
        val recommend = CompletableDeferred<Unit>()
        val follow = CompletableDeferred<Unit>()
        val fresh = CompletableDeferred<IllustResponse>()
        val slowTags = CompletableDeferred<List<TrendingTag>>()
        tagSnapshot = { slowTags.await() }
        tags = { slowTags.await() }
        snapshot = {
            if (it == HomeTab.RECOMMEND) recommend.await() else follow.await()
            listOf(Illust(1)) to "cached"
        }
        firstPage = { fresh.await() }
        start()
        runCurrent()
        assertEquals(listOf(HomeTab.RECOMMEND), restores)
        assertTrue(requests.isEmpty())

        repeat(2) { vm.selectTab(HomeTab.FOLLOW) }
        vm.selectTab(HomeTab.RECOMMEND)
        recommend.complete(Unit)
        runCurrent()
        assertEquals(listOf(HomeTab.RECOMMEND, HomeTab.FOLLOW), restores)
        assertEquals(listOf(HomeTab.RECOMMEND), requests)
        assertEquals(listOf(Illust(1)), vm.recommendPaged.items.value)
        assertTrue(vm.recommendPaged.isStale.value)

        fresh.complete(IllustResponse(listOf(Illust(2))))
        runCurrent()
        assertEquals(listOf(Illust(2)), vm.recommendPaged.items.value)
        assertFalse(vm.recommendPaged.isStale.value)
        follow.complete(Unit)
        runCurrent()
        vm.selectTab(HomeTab.FOLLOW)
        runCurrent()
        assertEquals(listOf(HomeTab.RECOMMEND, HomeTab.FOLLOW), requests)
        assertEquals(requests, restores)
        assertEquals(listOf(Illust(2)), vm.followingPaged.items.value)
    }

    @Test
    fun successfulEmptyTabStaysLoadedAndFailedTagRefreshKeepsNamesAndPages() = runTest(dispatcher) {
        var calls = 0
        tags = { if (++calls == 1) listOf(TrendingTag("sky")) else error("offline") }
        firstPage = { if (it == HomeTab.RECOMMEND) IllustResponse(listOf(Illust(9))) else IllustResponse() }
        start()
        runCurrent()
        repeat(3) {
            vm.selectTab(HomeTab.FOLLOW)
            runCurrent()
            vm.selectTab(HomeTab.RECOMMEND)
            runCurrent()
        }
        assertEquals(listOf(HomeTab.RECOMMEND, HomeTab.FOLLOW), requests)
        assertEquals(1, calls)
        repeat(2) { vm.pullRefresh() }
        runCurrent()
        assertEquals(2, calls)
        assertEquals(listOf(TrendingTag("sky")), vm.trendingTags.value)
        assertEquals(listOf(Illust(9)), vm.recommendPaged.items.value)
        assertTrue(messages.isEmpty())
    }

    @Test
    fun tagsCanFinishBeforeRecommendationAndLateSnapshotCannotReplaceFreshTags() = runTest(dispatcher) {
        val delayed = CompletableDeferred<List<TrendingTag>>()
        snapshot = { if (it == HomeTab.RECOMMEND) awaitCancellation() else null }
        firstPage = { IllustResponse(listOf(Illust(2))) }
        tagSnapshot = { delayed.await() }
        val fresh = listOf(TrendingTag(tag = "fresh"))
        tags = { fresh }
        start()
        runCurrent()
        assertEquals(fresh, vm.trendingTags.value)
        delayed.complete(listOf(TrendingTag(tag = "old")))
        runCurrent()
        assertEquals(fresh, vm.trendingTags.value)
        assertTrue(requests.isEmpty())
        vm.selectTab(HomeTab.FOLLOW)
        runCurrent()
        assertEquals(listOf(HomeTab.FOLLOW), requests)
        assertEquals(listOf(Illust(2)), vm.followingPaged.items.value)
    }

    @Test
    fun diskFailureDoesNotBlockNetworkAndTagFailureKeepsCachedTags() = runTest(dispatcher) {
        snapshot = { error("disk") }
        firstPage = { IllustResponse(listOf(Illust(2))) }
        val cached = listOf(TrendingTag(tag = "cached"))
        tagSnapshot = { cached }
        tags = { error("offline") }
        start()
        runCurrent()
        assertEquals(listOf(Illust(2)), vm.recommendPaged.items.value)
        assertEquals(cached, vm.trendingTags.value)
        assertTrue(messages.isEmpty())
    }

    @Test
    fun pullDuringFirstLoadSharesRequestKeepsSnapshotAndCanContinueItsCursor() = runTest(dispatcher) {
        val network = CompletableDeferred<IllustResponse>()
        snapshot = { listOf(Illust(1)) to "cached" }
        firstPage = { network.await() }
        start()
        repeat(2) { vm.pullRefresh() }
        runCurrent()
        vm.retry()
        vm.loadMore()
        runCurrent()
        assertEquals(listOf(HomeTab.RECOMMEND), requests)
        assertTrue(cursors.isEmpty())
        network.completeExceptionally(IllegalStateException("offline"))
        runCurrent()
        assertTrue(vm.refreshingTabs.value.isEmpty())
        assertEquals(listOf(Illust(1)), vm.recommendPaged.items.value)
        assertTrue(vm.recommendPaged.isStale.value)
        assertEquals(UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR), messages.single())
        vm.loadMore()
        runCurrent()
        assertEquals(listOf("cached"), cursors)
        assertEquals(listOf(Illust(1), Illust(3)), vm.recommendPaged.items.value)
    }

    @Test
    fun concurrentPullsHaveSeparateIndicatorsAndFailureKeepsPreviousPage() = runTest(dispatcher) {
        firstPage = { IllustResponse(listOf(Illust(2)), "next") }
        start()
        vm.selectTab(HomeTab.FOLLOW)
        runCurrent()
        val pending = CompletableDeferred<IllustResponse>()
        firstPage = { if (it == HomeTab.FOLLOW) pending.await() else IllustResponse(listOf(Illust(4))) }
        vm.pullRefresh()
        vm.selectTab(HomeTab.RECOMMEND)
        assertEquals(setOf(HomeTab.FOLLOW), vm.refreshingTabs.value)
        vm.pullRefresh()
        runCurrent()
        assertEquals(setOf(HomeTab.FOLLOW), vm.refreshingTabs.value)
        assertEquals(listOf(Illust(4)), vm.recommendPaged.items.value)
        pending.completeExceptionally(IllegalStateException("offline"))
        runCurrent()
        assertTrue(vm.refreshingTabs.value.isEmpty())
        assertNull(vm.followingPaged.error.value)
        assertEquals(CoreR.string.core_msg_refresh_failed, messages.single().res)
        vm.loadMore(HomeTab.FOLLOW)
        runCurrent()
        assertEquals(listOf("next"), cursors)
        assertEquals(listOf(Illust(2), Illust(3)), vm.followingPaged.items.value)
        assertEquals(2, restores.size)
    }

    @Test
    fun emptyPageFailureOffersRetryAndCancellationIsSilent() = runTest(dispatcher) {
        firstPage = { error("offline") }
        start()
        runCurrent()
        assertEquals("offline", vm.recommendPaged.error.value)
        assertTrue(messages.isEmpty())
        vm.pullRefresh()
        runCurrent()
        assertEquals(CoreR.string.core_illust_load_failed_reason, messages.single().res)
        assertEquals(listOf("offline"), messages.single().args)
        firstPage = { throw CancellationException() }
        vm.pullRefresh()
        runCurrent()
        assertTrue(vm.refreshingTabs.value.isEmpty())
        assertEquals(1, messages.size)
        firstPage = { IllustResponse(listOf(Illust(1))) }
        vm.retry()
        runCurrent()
        assertEquals(listOf(Illust(1)), vm.recommendPaged.items.value)
        assertEquals(listOf(HomeTab.RECOMMEND), restores)
    }
}
