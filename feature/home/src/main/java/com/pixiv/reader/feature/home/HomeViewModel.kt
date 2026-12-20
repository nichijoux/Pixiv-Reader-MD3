package com.pixiv.reader.feature.home

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.data.HomeFeed
import com.pixiv.reader.core.data.HomeFeedSource
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

typealias HomeTab = HomeFeed

@HiltViewModel
class HomeViewModel internal constructor(
    private val feeds: HomeFeedSource,
    private val toggleFavorite: (CoroutineScope, Long, Boolean) -> Unit,
) : MessageViewModel() {
    @Inject constructor(feeds: FeedRepository, favoriteActions: FavoriteActions) :
        this(feeds, favoriteActions::toggleIllustFavoriteSilent)

    val recommendPaged = PagedState<Illust>(keySelector = { it.id })
    val followingPaged = PagedState<Illust>(keySelector = { it.id })

    private val _trendingTags = MutableStateFlow<List<TrendingTag>>(emptyList())
    val trendingTags: StateFlow<List<TrendingTag>> = _trendingTags.asStateFlow()

    private val _tab = MutableStateFlow(HomeTab.RECOMMEND)
    val tab: StateFlow<HomeTab> = _tab.asStateFlow()

    private val inFlight = mutableSetOf<HomeTab>()
    private val _restoredTabs = MutableStateFlow(emptySet<HomeTab>())
    val restoredTabs = _restoredTabs.asStateFlow()
    private val _refreshingTabs = MutableStateFlow(emptySet<HomeTab>())
    val refreshingTabs = _refreshingTabs.asStateFlow()

    init {
        retry(HomeTab.RECOMMEND)
        loadTrendingTags()
    }

    fun selectTab(tab: HomeTab) {
        _tab.value = tab
        val page = pagedFor(tab)
        val failedInitial = page.items.value.isEmpty() && page.error.value != null
        if (tab !in restoredTabs.value || page.isStale.value || failedInitial) retry(tab)
    }

    internal fun pagedFor(tab: HomeTab) = when (tab) {
        HomeTab.RECOMMEND -> recommendPaged
        HomeTab.FOLLOW -> followingPaged
    }

    fun loadMore(targetTab: HomeTab = _tab.value) {
        viewModelScope.launch { pagedFor(targetTab).loadMore() }
    }

    fun retry(targetTab: HomeTab = _tab.value) = load(targetTab, refresh = false)

    fun pullRefresh(targetTab: HomeTab = _tab.value) = load(targetTab, refresh = true)

    private fun load(tab: HomeTab, refresh: Boolean) {
        // 下拉可复用本页在途首载，仍按用户刷新反馈结果。入队前占位，避免快速切页重复读盘。
        if (refresh) _refreshingTabs.value += tab
        if (!inFlight.add(tab)) return
        viewModelScope.launch {
            val page = pagedFor(tab)
            try {
                if (tab !in restoredTabs.value) {
                    bestEffort {
                        feeds.restoreHome(tab)?.let { (items, nextUrl) ->
                            page.restoreSnapshot(items, nextUrl, feeds::nextIllusts)
                        }
                    }
                    _restoredTabs.value += tab
                }
                page.refreshPreserving({ feeds.home(tab) }, feeds::nextIllusts).onFailure { failure ->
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
                inFlight.remove(tab)
                _refreshingTabs.value -= tab
            }
        }
    }

    private fun loadTrendingTags() {
        val restore = viewModelScope.launch {
            val tags = bestEffort { feeds.restoreTags() } ?: return@launch
            ensureActive()
            _trendingTags.value = tags
        }
        viewModelScope.launch {
            val tags = bestEffort { feeds.trendingTags() } ?: return@launch
            restore.cancel()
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
