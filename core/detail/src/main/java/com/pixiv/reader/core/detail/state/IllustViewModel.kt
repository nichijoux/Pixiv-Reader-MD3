package com.pixiv.reader.core.detail.state

import com.pixiv.reader.core.network.model.detailWork
import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.ui.state.pageBatch
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.network.download.imageActions
import com.pixiv.reader.core.network.download.IllustDownloadLauncher
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.data.IllustRepository
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.data.SeriesRepository
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.launch

@HiltViewModel
class IllustViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val illustrations: IllustRepository,
    session: SessionManager,
    authors: UserRepository,
    private val series: SeriesRepository,
    val ugoiraLoader: UgoiraLoader,
    downloads: IllustDownloadLauncher,
    favoriteActions: FavoriteActions,
) : WorkDetailViewModel<Illust>(false, authors, favoriteActions) {

    val illustId: Long = savedStateHandle.get<Long>("illustId") ?: 0L

    val browseSession by lazy { com.pixiv.reader.core.ui.component.detail.IllustBrowseSessionStore.consumeFor(illustId) }

    val related = RelatedWorks(viewModelScope, Illust::id, { filter, item -> filter.content.accepts(item) }) { id, cursor ->
        illustrations.related(id, cursor).pageBatch()
    }
    override val detail = DetailController(
        scope = viewModelScope, initialId = illustId, initialType = "illust",
        fetch = illustrations::detail, project = Illust::detailWork,
        rememberVisit = { illustrations.recordVisit(it) }, related = related,
        loadSeries = { _, id -> DetailSeries(series.manga(id).illust_series_detail?.watchlist_added) },
        sizes = illustrations::detailSizes, cacheLimit = 12,
        bind = ::bind,
        extras = { work, cached -> if (!cached) launch { refreshAuthor(work) } },
    )

    init { load() }

    fun toggleRelatedFavorite(targetId: Long, nowFavorite: Boolean) {
        favorites.toggleIllustFavoriteSilent(viewModelScope, targetId, nowFavorite)
    }

    private val images = downloads.imageActions(viewModelScope, session, ::sendMessage)

    fun download(ugoiraFormat: UgoiraExportFormat = UgoiraExportFormat.MP4) {
        val state = uiState.value
        val item = state.source?.takeIf { it.id == state.id }
        images.download(item, state.id, item?.page_count ?: 0, format = ugoiraFormat.takeIf { item?.isGif() == true })
    }
}
