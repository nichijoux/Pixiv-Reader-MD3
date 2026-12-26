package com.pixiv.reader.feature.novel.state

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Novel
import com.pixiv.api.model.WatchlistSeries
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.data.NovelRepository
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.data.accepts
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.data.SeriesRepository
import com.pixiv.reader.feature.novel.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.pixiv.reader.core.common.model.FeedRequests
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.ui.state.pageBatch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class NovelFeedViewModel @Inject constructor(
    private val feeds: FeedRepository,
    private val userPreferences: UserPreferences,
    private val series: SeriesRepository,
    private val favoriteActions: FavoriteActions,
    private val novels: NovelRepository,
) : MessageViewModel() {

    private var rules: FeedFilter? = null
    private var followRules: FeedFilter? = null
    private var selected: NovelChannel? = null
    private val requests = FeedRequests<NovelChannel>()
    val refreshing = requests.refreshing
    val feed = PagedState<Novel>(accepts = { rules?.accepts(it) == true }, keySelector = Novel::id)
    val recentReading = novels.recentReading()
        .combine(userPreferences.blockedTargets) { entries, blocked ->
            entries.filterNot { "novel:${it.novelId}" in blocked }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val follow = PagedState<Novel>(accepts = { followRules?.accepts(it) == true }, keySelector = Novel::id)

    val watchStates = favoriteActions.novelWatchlist
    val watchlist = PagedState<WatchlistSeries>(keySelector = { it.id })

    private val pendingFavorites = mutableSetOf<Long>()

    private val _watchlistInfos = MutableStateFlow<Map<Long, SeriesDetailInfo>>(emptyMap())
    val watchlistInfos: StateFlow<Map<Long, SeriesDetailInfo>> = _watchlistInfos.asStateFlow()

    val novelDefaultLanguage: StateFlow<NovelLanguageFilter> = userPreferences.novelDefaultLanguage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NovelLanguageFilter.ALL)

    init {
        viewModelScope.launch {
            userPreferences.feedFilter.collect { filter ->
                for (channel in listOf(NovelChannel.RECOMMEND, NovelChannel.FOLLOW)) {
                    val next = channel.filter(filter)
                    val previous = if (channel == NovelChannel.RECOMMEND) rules else followRules
                    if (previous == next) continue
                    requests.cancel(channel)
                    if (channel == NovelChannel.RECOMMEND) rules = next else followRules = next
                    pagedFor(channel).reset()
                    if (selected == channel) load(channel)
                }
            }
        }
    }

    fun select(channel: NovelChannel) {
        selected = channel
        load(channel)
    }

    internal fun pagedFor(channel: NovelChannel) = if (channel == NovelChannel.RECOMMEND) feed else follow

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
        val recommend = channel == NovelChannel.RECOMMEND
        val filter = (if (recommend) rules else followRules) ?: return
        requests.submit(
            viewModelScope, channel, pagedFor(channel).controller, refresh,
            fetch = { feeds.novels(channel, it).pageBatch() },
            restore = if (!recommend) null else ({
                feeds.restoreNovels(filter)?.let { (items, next) -> PageBatch(items, next) }
            }),
            save = if (!recommend) null else ({ items, next -> feeds.saveNovels(filter, items, next) }),
            onFailure = { refreshFailed() },
        )
    }

    fun loadMore(channel: NovelChannel) {
        viewModelScope.launch {
            if (channel == NovelChannel.WATCHLIST) {
                watchlist.loadMore()
                loadWatchlistInfos()
            } else pagedFor(channel).loadMore()
        }
    }

    private fun loadWatchlistInfos(forceRefresh: Boolean = false) {
        // 主列表已可用，刷新指示无需等所有系列详情逐批返回。
        val ids = watchlist.items.value.filterNot { it.isMasked }.map { it.id }
        viewModelScope.launch { series.loadNovelInfos(ids, _watchlistInfos, forceRefresh = forceRefresh) }
    }

    /** 取真实落盘值而非 stateIn 占位（首帧定位用）。 */
    suspend fun loadDefaultTab() = NovelChannel.initial(userPreferences.novelDefaultTab.first().value)

    /** 移除单条继续阅读记录；仅在线系列按 seriesId 清理，本地按格式与分册单独处理。 */
    fun removeContinueReading(entry: ReadingProgressEntity) {
        viewModelScope.launch {
            val snapshot = novels.removeReading(entry)
            if (snapshot.isEmpty()) return@launch
            sendMessage(
                UiMessage(
                    res = R.string.novel_continue_reading_removed,
                    type = MessageType.INFO,
                    actionRes = CoreR.string.core_action_undo,
                    onAction = {
                        viewModelScope.launch { runCatching { novels.undoRemoval(snapshot) } }
                    },
                ),
            )
        }
    }

    /** 清除全部在线小说阅读进度（不影响本地 TXT/EPUB/MD 文件进度），支持短时撤销写回。 */
    fun clearContinueReading() {
        viewModelScope.launch {
            val snapshot = runCatching { novels.clearReading() }.getOrDefault(emptyList())
            if (snapshot.isEmpty()) return@launch
            sendMessage(
                UiMessage(
                    res = R.string.novel_continue_reading_cleared,
                    type = MessageType.INFO,
                    actionRes = CoreR.string.core_action_undo,
                    onAction = {
                        viewModelScope.launch { runCatching { novels.undoRemoval(snapshot) } }
                    },
                ),
            )
        }
    }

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
