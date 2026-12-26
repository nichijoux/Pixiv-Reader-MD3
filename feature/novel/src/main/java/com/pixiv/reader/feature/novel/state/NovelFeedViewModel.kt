package com.pixiv.reader.feature.novel.state

import com.pixiv.reader.core.common.model.ChannelFeeds
import com.pixiv.reader.core.common.model.FeedChannel
import com.pixiv.reader.core.common.model.PageController
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Novel
import com.pixiv.api.model.WatchlistSeries
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.data.NovelRepository
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.data.accepts
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.data.SeriesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.pixiv.reader.core.common.model.FeedRequests
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.ui.state.pageBatch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class NovelFeedViewModel @Inject constructor(
    private val feeds: FeedRepository,
    private val userPreferences: UserPreferences,
    private val series: SeriesRepository,
    private val favoriteActions: FavoriteActions,
    novels: NovelRepository,
    actions: LocalActions,
) : MessageViewModel() {

    val channels = ChannelFeeds<NovelChannel, Novel>(
        viewModelScope, listOf(NovelChannel.RECOMMEND, NovelChannel.FOLLOW), initial = null,
        rules = { channel, rules -> channel.filter(rules) }, failed = { _, _ -> refreshFailed() },
    ) { channel, rules ->
        val cached = channel == NovelChannel.RECOMMEND
        FeedChannel(
            PageController(accepts = { rules.accepts(it) }, keyOf = Novel::id),
            restore = if (!cached) null else ({
                feeds.restoreNovels(rules)?.let { (items, next) -> PageBatch(items, next) }
            }),
            save = if (!cached) null else ({ items, next -> feeds.saveNovels(rules, items, next) }),
            fetch = { feeds.novels(channel, it).pageBatch() },
        )
    }
    private val requests = FeedRequests<NovelChannel>()
    val refreshing = requests.refreshing
    val reading = ReadingShelf(viewModelScope, novels, actions, libraryEdits, userPreferences.blockedTargets)

    val watchStates = favoriteActions.novelWatchlist
    val watchlist = PagedState<WatchlistSeries>(keySelector = { it.id })

    private val pendingFavorites = mutableSetOf<Long>()

    private val _watchlistInfos = MutableStateFlow<Map<Long, SeriesDetailInfo>>(emptyMap())
    val watchlistInfos: StateFlow<Map<Long, SeriesDetailInfo>> = _watchlistInfos.asStateFlow()

    val novelDefaultLanguage: StateFlow<NovelLanguageFilter> = userPreferences.novelDefaultLanguage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NovelLanguageFilter.ALL)

    init {
        viewModelScope.launch { userPreferences.feedFilter.collect(channels::bind) }
    }

    fun select(channel: NovelChannel) {
        channels.select(channel.takeUnless { it == NovelChannel.WATCHLIST })
        if (channel == NovelChannel.WATCHLIST) load(channel)
    }

    private suspend fun refreshFailed() {
        sendMessage(UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR))
    }

    fun load(channel: NovelChannel, refresh: Boolean = false) {
        if (channel == NovelChannel.WATCHLIST) {
            if (refresh && watchlist.needsInitialLoad(refresh = true)) favoriteActions.resetWatchUndo(novel = true)
            requests.submit(
                viewModelScope, channel, watchlist.controller, refresh,
                fetch = { cursor ->
                    (if (cursor == null) feeds.novelWatchlist() else feeds.nextWatchlist(true, cursor)).pageBatch()
                },
                onSuccess = ::loadWatchlistInfos, onFailure = { refreshFailed() },
            )
            return
        }
        channels.load(channel, refresh)
    }

    fun loadMoreWatches() {
        viewModelScope.launch {
            watchlist.loadMore()
            loadWatchlistInfos()
        }
    }

    private fun loadWatchlistInfos(forceRefresh: Boolean = false) {
        // 主列表已可用，刷新指示无需等所有系列详情逐批返回。
        val ids = watchlist.items.value.filterNot { it.isMasked }.map { it.id }
        viewModelScope.launch { series.loadNovelInfos(ids, _watchlistInfos, forceRefresh = forceRefresh) }
    }

    /** 取真实落盘值而非 stateIn 占位（首帧定位用）。 */
    suspend fun loadDefaultTab() = NovelChannel.initial(userPreferences.novelDefaultTab.first().value)

    fun toggleNovelFavorite(novelId: Long, nowFavorite: Boolean) {
        if (!pendingFavorites.add(novelId)) return
        viewModelScope.launch {
            try {
                favoriteActions.toggleNovelFavorite(novelId, nowFavorite)
                    .onSuccess {
                        sendMessage(UiMessage(if (nowFavorite) CoreR.string.core_msg_bookmarked else CoreR.string.core_msg_unbookmarked))
                    }.onFailure {
                        sendMessage(
                            UiMessage(
                                CoreR.string.core_msg_action_failed,
                                listOf(it.message ?: ""),
                                MessageType.ERROR,
                            ),
                        )
                    }
            } finally {
                pendingFavorites.remove(novelId)
            }
        }
    }
}
