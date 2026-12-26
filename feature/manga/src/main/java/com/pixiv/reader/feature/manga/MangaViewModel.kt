package com.pixiv.reader.feature.manga

import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.common.model.ChannelFeeds
import com.pixiv.reader.core.common.model.FeedChannel
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.common.model.selectState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.ui.state.pageBatch
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.data.accepts
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class MangaViewModel @Inject constructor(
    private val feeds: FeedRepository,
    val ugoiraLoader: UgoiraLoader,
    private val favoriteActions: FavoriteActions,
    preferences: UserPreferences,
) : ViewModel() {

    val channels = ChannelFeeds<MangaContentType, Illust>(
        viewModelScope, MangaContentType.entries, MangaContentType.ILLUST,
    ) { tab, rules ->
        FeedChannel(
            PageController(
                accepts = { rules.accepts(it) && (tab != MangaContentType.UGOIRA || it.isGif()) },
                keyOf = Illust::id,
            ),
        ) { feeds.artwork(tab, it).pageBatch() }
    }
    val tab = channels.selected.selectState { requireNotNull(it) }

    init {
        viewModelScope.launch { preferences.feedFilter.collect(channels::bind) }
    }

    fun toggleFavorite(work: Work, enabled: Boolean) =
        favoriteActions.toggleFavoriteSilent(viewModelScope, work, enabled)
}
