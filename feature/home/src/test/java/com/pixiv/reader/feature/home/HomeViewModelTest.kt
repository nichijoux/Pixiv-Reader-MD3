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
import com.pixiv.reader.core.data.HomeFeed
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
    private val restores = mutableListOf<HomeFeed>()
    private val requests = mutableListOf<HomeFeed>()
    private val cursors = mutableListOf<String>()
    private val messages = mutableListOf<UiMessage>()
    private var snapshot: suspend (HomeFeed) -> Pair<List<Illust>, String?>? = { null }
    private var firstPage: suspend (HomeFeed) -> IllustResponse = { IllustResponse() }
    private var tagSnapshot: suspend () -> List<TrendingTag>? = { null }
    private var tags: suspend () -> List<TrendingTag> = { emptyList() }
    private val saved = mutableMapOf<Pair<HomeFeed, FeedFilter>, Pair<List<Illust>, String?>>()
    private val source = object : HomeFeedSource {
        override suspend fun restoreHome(feed: HomeFeed, rules: FeedFilter): Pair<List<Illust>, String?>? {
            restores += feed
            return snapshot(feed) ?: saved[feed to rules]
        }

        override suspend fun saveHome(feed: HomeFeed, rules: FeedFilter, items: List<Illust>, nextUrl: String?) {
            saved[feed to rules] = items to nextUrl
        }

        override suspend fun home(feed: HomeFeed, cursor: String?): IllustResponse {
            if (cursor != null) {
                cursors += cursor
                return IllustResponse(listOf(Illust(3)))
            }
            requests += feed
            return firstPage(feed)
        }

        override suspend fun restoreTags() = tagSnapshot()
        override suspend fun trendingTags() = tags()
    }
    private lateinit var vm: HomeViewModel
    private val home get() = vm.home
    private val recommended get() = home.channels.feeds.value.getValue(HomeFeed.RECOMMEND).pages
    private val following get() = home.channels.feeds.value.getValue(HomeFeed.FOLLOW).pages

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
        assertEquals(listOf(Illust(2)), recommended.items.value)
        delayed.complete(Unit)
        runCurrent()
        assertEquals(listOf("a"), cursors)
        assertEquals(listOf(Illust(3)) to null, saved[HomeFeed.RECOMMEND to strict])
        assertEquals(listOf(Illust(3)), recommended.items.value)
        filters.emit(strict.copy(language = NovelLanguageFilter.JAPANESE))
        runCurrent()
        assertEquals(listOf(HomeFeed.RECOMMEND), requests)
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
        assertEquals(listOf(Illust(2)), recommended.items.value)
        late.complete(Unit)
        runCurrent()
        assertEquals(mapOf((HomeFeed.RECOMMEND to strict) to (listOf(Illust(2)) to "new")), saved)
        firstPage = { error("offline") }
        filters.value = FeedFilter()
        runCurrent()
        assertTrue(recommended.items.value.isEmpty())
        assertFalse(recommended.hasMore.value)
        assertEquals("offline", recommended.error.value)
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
            if (it == HomeFeed.RECOMMEND) recommend.await() else follow.await()
            listOf(Illust(1)) to "cached"
        }
        firstPage = { fresh.await() }
        start()
        runCurrent()
        assertEquals(listOf(HomeFeed.RECOMMEND), restores)
        assertTrue(requests.isEmpty())

        repeat(2) { home.selectTab(HomeFeed.FOLLOW) }
        home.selectTab(HomeFeed.RECOMMEND)
        recommend.complete(Unit)
        runCurrent()
        assertEquals(listOf(HomeFeed.RECOMMEND, HomeFeed.FOLLOW), restores)
        assertEquals(listOf(HomeFeed.RECOMMEND), requests)
        assertEquals(listOf(Illust(1)), recommended.items.value)
        assertTrue(recommended.isStale.value)

        fresh.complete(IllustResponse(listOf(Illust(2))))
        runCurrent()
        assertEquals(listOf(Illust(2)), recommended.items.value)
        assertFalse(recommended.isStale.value)
        follow.complete(Unit)
        runCurrent()
        home.selectTab(HomeFeed.FOLLOW)
        runCurrent()
        assertEquals(listOf(HomeFeed.RECOMMEND, HomeFeed.FOLLOW), requests)
        assertEquals(requests, restores)
        assertEquals(listOf(Illust(2)), following.items.value)
    }

    @Test
    fun successfulEmptyTabStaysLoadedAndFailedTagRefreshKeepsNamesAndPages() = runTest(dispatcher) {
        var calls = 0
        tags = { if (++calls == 1) listOf(TrendingTag("sky")) else error("offline") }
        firstPage = { if (it == HomeFeed.RECOMMEND) IllustResponse(listOf(Illust(9))) else IllustResponse() }
        start()
        runCurrent()
        repeat(3) {
            home.selectTab(HomeFeed.FOLLOW)
            runCurrent()
            home.selectTab(HomeFeed.RECOMMEND)
            runCurrent()
        }
        assertEquals(listOf(HomeFeed.RECOMMEND, HomeFeed.FOLLOW), requests)
        assertEquals(1, calls)
        repeat(2) { home.pullRefresh() }
        runCurrent()
        assertEquals(2, calls)
        assertEquals(listOf(TrendingTag("sky")), home.trendingTags.value)
        assertEquals(listOf(Illust(9)), recommended.items.value)
        assertTrue(messages.isEmpty())
    }

    @Test
    fun tagsCanFinishBeforeRecommendationAndLateSnapshotCannotReplaceFreshTags() = runTest(dispatcher) {
        val delayed = CompletableDeferred<List<TrendingTag>>()
        snapshot = { if (it == HomeFeed.RECOMMEND) awaitCancellation() else null }
        firstPage = { IllustResponse(listOf(Illust(2))) }
        tagSnapshot = { delayed.await() }
        val fresh = listOf(TrendingTag(tag = "fresh"))
        tags = { fresh }
        start()
        runCurrent()
        assertEquals(fresh, home.trendingTags.value)
        delayed.complete(listOf(TrendingTag(tag = "old")))
        runCurrent()
        assertEquals(fresh, home.trendingTags.value)
        assertTrue(requests.isEmpty())
        home.selectTab(HomeFeed.FOLLOW)
        runCurrent()
        assertEquals(listOf(HomeFeed.FOLLOW), requests)
        assertEquals(listOf(Illust(2)), following.items.value)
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
        assertEquals(listOf(Illust(2)), recommended.items.value)
        assertEquals(cached, home.trendingTags.value)
        assertTrue(messages.isEmpty())
    }

    @Test
    fun pullDuringFirstLoadSharesRequestKeepsSnapshotAndCanContinueItsCursor() = runTest(dispatcher) {
        val network = CompletableDeferred<IllustResponse>()
        snapshot = { listOf(Illust(1)) to "cached" }
        firstPage = { network.await() }
        start()
        repeat(2) { home.pullRefresh() }
        runCurrent()
        home.channels.load(home.tab.value, force = true)
        home.channels.more(home.tab.value)
        runCurrent()
        assertEquals(listOf(HomeFeed.RECOMMEND), requests)
        assertTrue(cursors.isEmpty())
        network.completeExceptionally(IllegalStateException("offline"))
        runCurrent()
        assertTrue(home.channels.refreshing.value.isEmpty())
        assertEquals(listOf(Illust(1)), recommended.items.value)
        assertTrue(recommended.isStale.value)
        assertEquals(UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR), messages.single())
        home.channels.more(home.tab.value)
        runCurrent()
        assertEquals(listOf("cached"), cursors)
        assertEquals(listOf(Illust(1), Illust(3)), recommended.items.value)
    }

    @Test
    fun concurrentPullsHaveSeparateIndicatorsAndFailureKeepsPreviousPage() = runTest(dispatcher) {
        firstPage = { IllustResponse(listOf(Illust(2)), "next") }
        start()
        home.selectTab(HomeFeed.FOLLOW)
        runCurrent()
        val pending = CompletableDeferred<IllustResponse>()
        firstPage = { if (it == HomeFeed.FOLLOW) pending.await() else IllustResponse(listOf(Illust(4))) }
        home.pullRefresh()
        home.selectTab(HomeFeed.RECOMMEND)
        assertEquals(setOf(HomeFeed.FOLLOW), home.channels.refreshing.value)
        home.pullRefresh()
        runCurrent()
        assertEquals(setOf(HomeFeed.FOLLOW), home.channels.refreshing.value)
        assertEquals(listOf(Illust(4)), recommended.items.value)
        pending.completeExceptionally(IllegalStateException("offline"))
        runCurrent()
        assertTrue(home.channels.refreshing.value.isEmpty())
        assertNull(following.error.value)
        assertEquals(CoreR.string.core_msg_refresh_failed, messages.single().res)
        home.channels.more(HomeFeed.FOLLOW)
        runCurrent()
        assertEquals(listOf("next"), cursors)
        assertEquals(listOf(Illust(2), Illust(3)), following.items.value)
        assertEquals(2, restores.size)
    }

    @Test
    fun emptyPageFailureOffersRetryAndCancellationIsSilent() = runTest(dispatcher) {
        firstPage = { error("offline") }
        start()
        runCurrent()
        assertEquals("offline", recommended.error.value)
        assertTrue(messages.isEmpty())
        home.pullRefresh()
        runCurrent()
        assertEquals(CoreR.string.core_illust_load_failed_reason, messages.single().res)
        assertEquals(listOf("offline"), messages.single().args)
        firstPage = { throw CancellationException() }
        home.pullRefresh()
        runCurrent()
        assertTrue(home.channels.refreshing.value.isEmpty())
        assertEquals(1, messages.size)
        firstPage = { IllustResponse(listOf(Illust(1))) }
        home.channels.load(home.tab.value, force = true)
        runCurrent()
        assertEquals(listOf(Illust(1)), recommended.items.value)
        assertEquals(listOf(HomeFeed.RECOMMEND), restores)
    }
}
