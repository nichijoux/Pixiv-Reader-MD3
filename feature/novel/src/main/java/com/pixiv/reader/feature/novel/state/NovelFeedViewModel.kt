package com.pixiv.reader.feature.novel.state

import kotlinx.coroutines.flow.map
import com.pixiv.reader.feature.watchlist.WatchlistSession
import com.pixiv.reader.feature.watchlist.WatchlistSegment
import com.pixiv.reader.core.common.model.ChannelFeeds
import com.pixiv.reader.core.common.model.FeedChannel
import com.pixiv.reader.core.common.model.PageController
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.data.NovelRepository
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.data.accepts
import com.pixiv.reader.core.data.SeriesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.ui.state.pageBatch
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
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
    val watches = WatchlistSession(
        viewModelScope, WatchlistSegment.NOVEL, fetch = feeds::watchlist,
        overrides = { favoriteActions.watchlist(it).states }, resetUndo = favoriteActions::resetWatchUndo,
        enrich = { ids, target, novel, refresh -> series.fillSeries(ids, target, novel, forceRefresh = refresh) },
        failed = { refreshFailed() },
    )
    val reading = ReadingShelf(viewModelScope, novels, actions, libraryEdits, userPreferences.blockedTargets)

    val controls = relationControls(favoriteActions)
    val defaultPrivate get() = favoriteActions.defaultPrivate

    val novelDefaultLanguage: StateFlow<NovelLanguageFilter> = userPreferences.settings.map { it.novelLanguage }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NovelLanguageFilter.ALL)

    init {
        viewModelScope.launch { userPreferences.feedFilter.collect(channels::bind) }
    }

    private suspend fun refreshFailed() {
        sendMessage(UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR))
    }

    /** 取真实落盘值而非 stateIn 占位（首帧定位用）。 */
    suspend fun loadDefaultTab() = NovelChannel.initial(userPreferences.settings.first().novelTab.value)
}
