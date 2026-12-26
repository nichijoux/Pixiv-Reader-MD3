package com.pixiv.reader.feature.home

import com.pixiv.reader.core.common.model.HomeSession
import com.pixiv.reader.core.common.model.FeedChannel
import com.pixiv.reader.core.common.model.PageController
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.api.model.TrendingTag
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.common.model.PageBatch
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

    val home = HomeSession<Illust, TrendingTag>(
        viewModelScope, feeds::trendingTags, feeds::restoreTags,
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

    init {
        viewModelScope.launch { filters.collect(home.channels::bind) }
        home.loadTags()
    }

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        toggleFavorite(viewModelScope, illustId, nowFavorite)
}
