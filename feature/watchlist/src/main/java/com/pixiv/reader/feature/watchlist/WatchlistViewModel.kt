package com.pixiv.reader.feature.watchlist

import com.pixiv.reader.core.common.MessageType
import kotlinx.coroutines.CoroutineStart
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.Pageable
import com.pixiv.api.model.WatchlistSeries
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.data.SeriesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 「类型 × 分页」缓存与排行榜同款：每类型独立 [PagedState]，首次选中才请求，切回不重复请求。
 * 列表项不带封面，漫画封面 / 小说详情逐个经 [SeriesRepository] 补齐。
 */
@HiltViewModel
class WatchlistViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val feeds: FeedRepository,
    private val seriesRepository: SeriesRepository,
    private val favoriteActions: FavoriteActions,
) : MessageViewModel() {

    companion object {
        /** 路由参数 `watchlist?type=` 的取值。 */
        const val TYPE_NOVEL = "novel"
        const val TYPE_MANGA = "manga"
    }

    /** 缺省小说。 */
    private val initialSegment: WatchlistSegment =
        WatchlistSegment.parse(savedStateHandle.get<String>("type"))

    private val pages = mutableMapOf<String, PagedState<WatchlistSeries>>()

    fun watchStates(type: String) =
        if (type == TYPE_MANGA) favoriteActions.mangaWatchlist else favoriteActions.novelWatchlist

    private val loadedTypes = mutableSetOf<String>()

    /** 沿用路由字符串值，与 pages/loadedTypes 键一致。 */
    private val _type = MutableStateFlow(initialSegment.routeValue)
    val type: StateFlow<String> = _type.asStateFlow()

    /** 异步补齐的封面驱动瀑布流刷新。 */
    private val _mangaCovers = MutableStateFlow<Map<Long, String>>(emptyMap())
    val mangaCovers: StateFlow<Map<Long, String>> = _mangaCovers.asStateFlow()

    /** 与小说 Tab 追更页签 / 用户页系列列表共享同一缓存。 */
    private val _novelInfos = MutableStateFlow<Map<Long, SeriesDetailInfo>>(emptyMap())
    val novelInfos: StateFlow<Map<Long, SeriesDetailInfo>> = _novelInfos.asStateFlow()

    init {
        ensureLoaded(initialSegment.routeValue)
    }

    fun stateFor(type: String): PagedState<WatchlistSeries> =
        pages.getOrPut(type) { PagedState(keySelector = { it.id }) }

    fun selectType(type: String) {
        if (type == _type.value) return
        _type.value = type
        ensureLoaded(type)
    }

    fun retry(type: String) {
        ensureLoaded(type, force = true)
    }

    fun loadMore(type: String) {
        viewModelScope.launch { stateFor(type).loadMore() }
    }

    fun removeWatchlist(series: WatchlistSeries) {
        val type = _type.value
        val states = watchStates(type)
        if (states.value[series.id]?.isOn == false || states.value[series.id]?.inFlight == true) return
        val novel = type != TYPE_MANGA
        val toggle = if (novel) favoriteActions::toggleNovelWatchlist else favoriteActions::toggleMangaWatchlist
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            toggle(series.id, false)
                .onSuccess {
                    val current = favoriteActions.watchUndo(series.id, novel)
                    sendMessage(
                        UiMessage(
                            CoreR.string.core_msg_watching_removed,
                            type = MessageType.INFO,
                            actionRes = CoreR.string.core_action_undo,
                            onAction = {
                                viewModelScope.launch {
                                    if (current() && states.value[series.id]?.isOn == false) {
                                        toggle(series.id, true).onFailure { reportFailure(it) }
                                    }
                                }
                            },
                        ),
                    )
                }.onFailure { reportFailure(it) }
        }
    }

    private suspend fun reportFailure(error: Throwable) {
        sendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(error.message.orEmpty()), MessageType.ERROR))
    }

    private fun ensureLoaded(type: String, force: Boolean = false) {
        if (!force && type in loadedTypes) return
        loadedTypes += type
        if (force) favoriteActions.resetWatchUndo(type != TYPE_MANGA)
        viewModelScope.launch {
            stateFor(type).reloadWatchlist(
                fetch = {
                    if (type == TYPE_MANGA) feeds.mangaWatchlist()
                    else feeds.novelWatchlist()
                },
                fetchNext = feeds::nextWatchlist,
            )
        }
    }

    fun loadMangaCovers(series: List<WatchlistSeries>) {
        viewModelScope.launch { seriesRepository.loadMangaCovers(series.map { it.id }, _mangaCovers) }
    }

    fun loadNovelInfos(series: List<WatchlistSeries>) {
        viewModelScope.launch { seriesRepository.loadNovelInfos(series.map { it.id }, _novelInfos, concurrency = 4) }
    }
}

internal suspend fun PagedState<WatchlistSeries>.reloadWatchlist(
    fetch: suspend () -> Pageable<WatchlistSeries>,
    fetchNext: suspend (String) -> Pageable<WatchlistSeries>,
) {
    reset()
    loadInitial(fetch, fetchNext)
}

enum class WatchlistSegment(val routeValue: String) {
    NOVEL("novel"),
    MANGA("manga");

    companion object {
        fun parse(raw: String?): WatchlistSegment =
            if (raw == MANGA.routeValue) MANGA else NOVEL
    }
}
