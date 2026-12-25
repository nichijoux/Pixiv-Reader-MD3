package com.pixiv.reader.feature.novel.state

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Novel
import com.pixiv.api.model.WatchlistSeries
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.NovelDefaultTab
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** 冷启动先恢复推荐流快照再联网替换：秒开，且弱网/离线时快照内容仍保留。 */
@HiltViewModel
class NovelFeedViewModel @Inject constructor(
    private val feeds: FeedRepository,
    private val userPreferences: UserPreferences,
    private val series: SeriesRepository,
    private val favoriteActions: FavoriteActions,
    private val novels: NovelRepository,
) : MessageViewModel() {

    private val fetchFeedPage = feeds::recommendedNovels
    private val fetchNextFeedPage = feeds::nextNovels

    private var rules: FeedFilter? = null
    private var initialFeed: Job? = null
    val feed = PagedState<Novel>(accepts = { rules?.accepts(it) == true }, keySelector = Novel::id)
    val recentReading = novels.recentReading()
        .combine(userPreferences.blockedTargets) { entries, blocked ->
            entries.filterNot { "novel:${it.novelId}" in blocked }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 数据驻留 VM，切回 Tab 不重复请求。 */
    val follow = PagedState<Novel>(keySelector = { it.id })

    private var followInitialized = false

    val watchStates = favoriteActions.novelWatchlist
    val watchlist = PagedState<WatchlistSeries>(keySelector = { it.id })

    private val pendingFavorites = mutableSetOf<Long>()

    private var watchlistInitialized = false

    private val _watchlistInfos = MutableStateFlow<Map<Long, SeriesDetailInfo>>(emptyMap())
    val watchlistInfos: StateFlow<Map<Long, SeriesDetailInfo>> = _watchlistInfos.asStateFlow()

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    private val _isFollowRefreshing = MutableStateFlow(false)
    val isFollowRefreshing: StateFlow<Boolean> = _isFollowRefreshing.asStateFlow()

    private val _isWatchlistRefreshing = MutableStateFlow(false)
    val isWatchlistRefreshing: StateFlow<Boolean> = _isWatchlistRefreshing.asStateFlow()

    val novelDefaultLanguage: StateFlow<NovelLanguageFilter> = userPreferences.novelDefaultLanguage
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NovelLanguageFilter.ALL)

    init {
        viewModelScope.launch {
            userPreferences.feedFilter.collect { filter ->
                initialFeed?.cancel()
                rules = filter
                feed.reset()
                initialFeed = launch {
                    val snapshot = try {
                        feeds.restoreNovels(filter)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    ensureActive()
                    snapshot?.let { (items, nextUrl) -> feed.restoreSnapshot(items, nextUrl, fetchNextFeedPage) }
                    loadFeedInitial(filter)
                }
            }
        }
    }

    fun refresh() {
        initialFeed?.cancel()
        viewModelScope.launch { rules?.let { loadFeedInitial(it) } }
    }

    private suspend fun loadFeedInitial(filter: FeedFilter) =
        feed.refreshPreserving(fetchFeedPage, fetchNextFeedPage) { items, next ->
            feeds.saveNovels(filter, items, next)
        }

    fun loadMore() {
        viewModelScope.launch { feed.loadMore() }
    }

    private fun runRefreshing(flag: MutableStateFlow<Boolean>, block: suspend () -> Unit) {
        if (flag.value) return
        viewModelScope.launch {
            flag.value = true
            try {
                block()
            } finally {
                flag.value = false
            }
        }
    }

    fun pullRefresh() = runRefreshing(_isRefreshing) {
        initialFeed?.cancel()
        loadFeedInitial(rules ?: return@runRefreshing).onFailure {
            sendMessage(UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR))
        }
    }

    private suspend fun loadFollowPage(reset: Boolean) {
        if (reset) follow.reset()
        follow.loadInitial(
            fetch = { feeds.followingNovels("public") },
            fetchNext = fetchNextFeedPage,
        )
    }

    fun ensureFollowLoaded() {
        if (followInitialized) return
        followInitialized = true
        viewModelScope.launch { loadFollowPage(reset = false) }
    }

    fun refreshFollow() {
        followInitialized = true
        viewModelScope.launch { loadFollowPage(reset = true) }
    }

    fun loadMoreFollow() {
        viewModelScope.launch { follow.loadMore() }
    }

    fun pullRefreshFollow() = runRefreshing(_isFollowRefreshing) {
        follow.refreshPreserving(
            fetch = { feeds.followingNovels("public") },
            fetchNext = fetchNextFeedPage,
        ).onFailure {
            sendMessage(UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR))
        }
    }

    private suspend fun loadWatchlistPage(reset: Boolean) {
        if (reset) watchlist.reset()
        watchlist.loadInitial(
            fetch = feeds::novelWatchlist,
            fetchNext = feeds::nextWatchlist,
        )
        loadWatchlistInfos()
    }

    fun ensureWatchlistLoaded() {
        if (watchlistInitialized) return
        watchlistInitialized = true
        viewModelScope.launch { loadWatchlistPage(reset = false) }
    }

    fun refreshWatchlist() {
        watchlistInitialized = true
        viewModelScope.launch { loadWatchlistPage(reset = true) }
    }

    fun pullRefreshWatchlist() = runRefreshing(_isWatchlistRefreshing) {
        watchlist.refreshPreserving(
            fetch = feeds::novelWatchlist,
            fetchNext = feeds::nextWatchlist,
        ).onSuccess {
            loadWatchlistInfos(forceRefresh = true)
        }.onFailure {
            sendMessage(UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR))
        }
    }

    fun loadMoreWatchlist() {
        viewModelScope.launch {
            watchlist.loadMore()
            loadWatchlistInfos()
        }
    }

    private fun loadWatchlistInfos(forceRefresh: Boolean = false) {
        // 主列表已可用，刷新指示无需等所有系列详情逐批返回。
        val ids = watchlist.items.value.map { it.id }
        viewModelScope.launch { series.loadNovelInfos(ids, _watchlistInfos, forceRefresh = forceRefresh) }
    }

    /** 取真实落盘值而非 stateIn 占位（首帧定位用）。 */
    suspend fun loadDefaultTab(): NovelDefaultTab = userPreferences.novelDefaultTab.first()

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
