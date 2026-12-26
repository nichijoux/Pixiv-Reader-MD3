package com.pixiv.reader.feature.home

import com.pixiv.reader.core.common.model.ChannelFeeds
import com.pixiv.reader.core.common.model.FeedChannel
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.common.model.selectState
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.loadFailureMessage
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
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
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

    private val trends = TrendingTags<TrendingTag>()
    val trendingTags = trends.tags
    val channels = ChannelFeeds<HomeTab, Illust>(
        viewModelScope, HomeTab.entries, HomeTab.RECOMMEND,
        failed = { hasContent, failure ->
            sendMessage(if (hasContent) UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR)
            else loadFailureMessage(failure, CoreR.string.core_illust_load_failed_reason, CoreR.string.core_illust_load_failed))
        },
    ) { tab, rules ->
        FeedChannel(
            pages = PageController(accepts = { rules.accepts(it) }, keyOf = Illust::id),
            restore = { feeds.restoreHome(tab, rules)?.let { (items, next) -> PageBatch(items, next) } },
            save = { items, next -> feeds.saveHome(tab, rules, items, next) },
            fetch = { feeds.home(tab, it).pageBatch() },
        )
    }
    val tab = channels.selected.selectState { requireNotNull(it) }
    val refreshingTabs = channels.refreshing
    val recommendPaged get() = channels.feeds.value.getValue(HomeTab.RECOMMEND).pages
    val followingPaged get() = channels.feeds.value.getValue(HomeTab.FOLLOW).pages

    init {
        viewModelScope.launch { filters.collect(channels::bind) }
        loadTrendingTags()
    }

    fun selectTab(tab: HomeTab) {
        channels.select(tab)
        loadTrendingTags()
    }

    fun loadMore(targetTab: HomeTab = tab.value) = channels.more(targetTab)
    fun retry(targetTab: HomeTab = tab.value) = channels.load(targetTab, force = true)

    fun pullRefresh(targetTab: HomeTab = tab.value) {
        channels.load(targetTab, refresh = true)
        if (targetTab == HomeTab.RECOMMEND) loadTrendingTags(refresh = true)
    }

    private fun loadTrendingTags(refresh: Boolean = false) =
        trends.load(viewModelScope, refresh, feeds::restoreTags, feeds::trendingTags)

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        toggleFavorite(viewModelScope, illustId, nowFavorite)
}
