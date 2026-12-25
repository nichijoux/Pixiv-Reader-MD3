package com.pixiv.reader.feature.home

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.common.model.shouldLoadFeed
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.data.HomeFeed
import com.pixiv.reader.core.data.HomeFeedSource
import com.pixiv.reader.core.data.accepts
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

typealias HomeTab = HomeFeed

@HiltViewModel
class HomeViewModel internal constructor(
    private val feeds: HomeFeedSource,
    filters: Flow<FeedFilter>,
    private val toggleFavorite: (CoroutineScope, Long, Boolean) -> Unit,
) : MessageViewModel() {
    @Inject constructor(feeds: FeedRepository, preferences: UserPreferences, favoriteActions: FavoriteActions) :
        this(feeds, preferences.feedFilter, favoriteActions::toggleIllustFavoriteSilent)

    private var rules: FeedFilter? = null
    private fun newPage() = PagedState<Illust>(accepts = { rules?.accepts(it) == true }, keySelector = Illust::id)
    val recommendPaged = newPage()
    val followingPaged = newPage()

    private val _trendingTags = MutableStateFlow<List<TrendingTag>>(emptyList())
    private var tagsLoaded = false
    private var tagRequest: Job? = null
    private var tagRestore: Job? = null
    val trendingTags: StateFlow<List<TrendingTag>> = _trendingTags.asStateFlow()

    private val _tab = MutableStateFlow(HomeTab.RECOMMEND)
    val tab: StateFlow<HomeTab> = _tab.asStateFlow()

    private val inFlight = mutableMapOf<HomeTab, Job>()
    private val _restoredTabs = MutableStateFlow(emptySet<HomeTab>())
    val restoredTabs = _restoredTabs.asStateFlow()
    private val _refreshingTabs = MutableStateFlow(emptySet<HomeTab>())
    val refreshingTabs = _refreshingTabs.asStateFlow()

    init {
        // 首次读盘必须等待真实偏好，不能先按默认不过滤恢复再交给界面隐藏。
        viewModelScope.launch {
            filters.map { it.copy(language = NovelLanguageFilter.ALL) }.distinctUntilChanged().collect { filter ->
                if (rules != null) {
                    inFlight.values.toList().forEach { it.cancel() }
                    inFlight.clear()
                    recommendPaged.reset()
                    followingPaged.reset()
                    _restoredTabs.value = emptySet()
                    _refreshingTabs.value = emptySet()
                }
                rules = filter
                retry()
            }
        }
        loadTrendingTags()
    }

    fun selectTab(tab: HomeTab) {
        _tab.value = tab
        val page = pagedFor(tab)
        val failedInitial = page.items.value.isEmpty() && !page.hasMore.value && page.error.value != null
        if (shouldLoadFeed(tab in restoredTabs.value, tab in inFlight, stale = page.isStale.value,
                failedInitial = failedInitial)) retry(tab)
        loadTrendingTags()
    }

    internal fun pagedFor(tab: HomeTab) = when (tab) {
        HomeTab.RECOMMEND -> recommendPaged
        HomeTab.FOLLOW -> followingPaged
    }

    fun loadMore(targetTab: HomeTab = _tab.value) {
        viewModelScope.launch { pagedFor(targetTab).loadMore() }
    }

    fun retry(targetTab: HomeTab = _tab.value) = load(targetTab, refresh = false)

    fun pullRefresh(targetTab: HomeTab = _tab.value) {
        load(targetTab, refresh = true)
        if (targetTab == HomeTab.RECOMMEND) loadTrendingTags(refresh = true)
    }

    private fun load(tab: HomeTab, refresh: Boolean) {
        // 下拉可复用本页在途首载，仍按用户刷新反馈结果。入队前占位，避免快速切页重复读盘。
        if (refresh) _refreshingTabs.value += tab
        val filter = rules ?: return
        if (tab in inFlight) return
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            val page = pagedFor(tab)
            try {
                if (tab !in restoredTabs.value) {
                    bestEffort {
                        feeds.restoreHome(tab, filter)?.let { (items, nextUrl) ->
                            ensureActive()
                            page.restoreSnapshot(items, nextUrl, feeds::nextIllusts)
                        }
                    }
                    ensureActive()
                    _restoredTabs.value += tab
                }
                page.refreshPreserving({ feeds.home(tab) }, feeds::nextIllusts) { items, next ->
                    feeds.saveHome(tab, filter, items, next)
                }.onFailure { failure ->
                    if (tab !in refreshingTabs.value) return@onFailure
                    val message = if (page.items.value.isNotEmpty()) {
                        UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR)
                    } else {
                        loadFailureMessage(
                            failure,
                            CoreR.string.core_illust_load_failed_reason,
                            CoreR.string.core_illust_load_failed,
                        )
                    }
                    sendMessage(message)
                }
            } finally {
                if (inFlight[tab] === coroutineContext.job) {
                    inFlight.remove(tab)
                    _refreshingTabs.value -= tab
                }
            }
        }
        inFlight[tab] = job
        job.start()
    }

    private fun loadTrendingTags(refresh: Boolean = false) {
        if (!shouldLoadFeed(tagsLoaded, tagRequest?.isActive == true, refresh = refresh)) return
        if (tagRestore == null) tagRestore = viewModelScope.launch {
            val tags = bestEffort { feeds.restoreTags() } ?: return@launch
            ensureActive()
            _trendingTags.value = tags
        }
        tagRequest = viewModelScope.launch {
            val tags = bestEffort { feeds.trendingTags() } ?: return@launch
            ensureActive()
            tagRestore?.cancel()
            tagsLoaded = true
            _trendingTags.value = tags
        }
    }

    // 读盘失败不应跳过联网，标签不可用也不影响作品列表。
    private suspend fun <T> bestEffort(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        toggleFavorite(viewModelScope, illustId, nowFavorite)
}
