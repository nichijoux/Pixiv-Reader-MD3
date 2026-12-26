package com.pixiv.reader.feature.manga

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.model.FeedRequests
import com.pixiv.reader.core.ui.state.pageBatch
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.data.accepts
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import com.pixiv.reader.core.ui.state.PagedState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

@HiltViewModel
class MangaViewModel @Inject constructor(
    private val feeds: FeedRepository,
    val ugoiraLoader: UgoiraLoader,
    private val favoriteActions: FavoriteActions,
    preferences: UserPreferences,
) : ViewModel() {

    private var rules: FeedFilter? = null
    private val pages = MangaContentType.entries.associateWith { type ->
        PagedState<Illust>(
            accepts = { rules?.accepts(it) == true && (type != MangaContentType.UGOIRA || it.isGif()) },
            keySelector = Illust::id,
        )
    }

    private val _tab = MutableStateFlow(MangaContentType.ILLUST)
    val tab: StateFlow<MangaContentType> = _tab.asStateFlow()

    private val requests = FeedRequests<MangaContentType>()
    val refreshingTabs = requests.refreshing

    init {
        viewModelScope.launch {
            preferences.feedFilter.map { it.withoutNovelLanguage() }.distinctUntilChanged().collect {
                rules = it
                pages.forEach { (key, page) ->
                    requests.cancel(key)
                    page.reset()
                }
                load(_tab.value)
            }
        }
    }

    fun selectTab(tab: MangaContentType) {
        _tab.value = tab
        load(tab)
    }

    fun loadMore(tab: MangaContentType) {
        viewModelScope.launch { pagedFor(tab).loadMore() }
    }

    internal fun pagedFor(type: MangaContentType) = pages.getValue(type)

    fun load(tab: MangaContentType, refresh: Boolean = false) {
        if (rules == null) return
        requests.submit(
            viewModelScope, tab, pagedFor(tab).controller, refresh,
            fetch = { feeds.artwork(tab, it).pageBatch() },
        )
    }

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleIllustFavoriteSilent(viewModelScope, illustId, nowFavorite)
}
