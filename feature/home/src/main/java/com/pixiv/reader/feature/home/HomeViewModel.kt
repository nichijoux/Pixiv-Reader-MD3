package com.pixiv.reader.feature.home

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.common.model.FeedRequests
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.TrendingTags
import com.pixiv.reader.core.ui.state.pageBatch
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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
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

    private val trends = TrendingTags<TrendingTag>()
    val trendingTags = trends.tags

    private val _tab = MutableStateFlow(HomeTab.RECOMMEND)
    val tab: StateFlow<HomeTab> = _tab.asStateFlow()

    private val requests = FeedRequests<HomeTab>()
    private val pendingPulls = mutableSetOf<HomeTab>()
    val refreshingTabs = requests.refreshing

    init {
        // 首次读盘必须等待真实偏好，不能先按默认不过滤恢复再交给界面隐藏。
        viewModelScope.launch {
            filters.map { it.withoutNovelLanguage() }.distinctUntilChanged().collect { filter ->
                if (rules != null) {
                    HomeTab.entries.forEach { tab ->
                        requests.cancel(tab)
                        pagedFor(tab).reset()
                    }
                }
                rules = filter
                val selected = tab.value
                load(selected, refresh = pendingPulls.remove(selected))
                pendingPulls.forEach { load(it, refresh = true) }
                pendingPulls.clear()
            }
        }
        loadTrendingTags()
    }

    fun selectTab(tab: HomeTab) {
        _tab.value = tab
        load(tab)
        loadTrendingTags()
    }

    internal fun pagedFor(tab: HomeTab) = when (tab) {
        HomeTab.RECOMMEND -> recommendPaged
        HomeTab.FOLLOW -> followingPaged
    }

    fun loadMore(targetTab: HomeTab = _tab.value) {
        viewModelScope.launch { pagedFor(targetTab).loadMore() }
    }

    fun retry(targetTab: HomeTab = _tab.value) = load(targetTab, force = true)

    fun pullRefresh(targetTab: HomeTab = _tab.value) {
        load(targetTab, refresh = true)
        if (targetTab == HomeTab.RECOMMEND) loadTrendingTags(refresh = true)
    }

    private fun load(tab: HomeTab, refresh: Boolean = false, force: Boolean = false) {
        // 偏好尚未送达时也要记住下拉意图，让首载共用请求并反馈失败。
        val filter = rules ?: run {
            if (refresh) pendingPulls += tab
            return
        }
        val page = pagedFor(tab)
        requests.submit(
            viewModelScope, tab, page.controller, refresh, force,
            fetch = { feeds.home(tab, it).pageBatch() },
            restore = { feeds.restoreHome(tab, filter)?.let { (items, next) -> PageBatch(items, next) } },
            save = { items, next -> feeds.saveHome(tab, filter, items, next) },
            onFailure = { failure ->
                val message = if (page.items.value.isNotEmpty()) {
                    UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR)
                } else {
                    loadFailureMessage(failure, CoreR.string.core_illust_load_failed_reason, CoreR.string.core_illust_load_failed)
                }
                sendMessage(message)
            },
        )
    }

    private fun loadTrendingTags(refresh: Boolean = false) =
        trends.load(viewModelScope, refresh, feeds::restoreTags, feeds::trendingTags)

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        toggleFavorite(viewModelScope, illustId, nowFavorite)
}
