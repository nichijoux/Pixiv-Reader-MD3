package com.pixiv.reader.core.detail.state

import com.pixiv.reader.core.network.model.work
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.download.NovelExports
import com.pixiv.reader.core.network.novel.submitExport
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.network.favorite.BookmarkEditorFactory
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.data.NovelRepository
import com.pixiv.reader.core.data.DownloadRepository
import com.pixiv.reader.core.network.novel.NovelDownloadLauncher
import com.pixiv.reader.core.network.novel.SeriesSelection
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.data.SeriesRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class NovelViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val novels: NovelRepository,
    records: DownloadRepository,
    session: SessionManager,
    authors: UserRepository,
    private val series: SeriesRepository,
    filters: Flow<FeedFilter>,
    editors: BookmarkEditorFactory,
    private val downloads: NovelDownloadLauncher,
    favoriteActions: FavoriteActions,
) : WorkDetailViewModel<Novel>(true, authors, editors, favoriteActions) {

    val directory = NovelDirectory(viewModelScope, filters, series::allChapters)
    override val detail = DetailController(
        scope = viewModelScope, initialId = savedStateHandle.get<Long>("novelId") ?: 0L, initialType = "novel",
        fetch = novels::detail, project = { it.work().copy(captionHtml = it.caption) },
        rememberVisit = { novels.recordVisit(it) }, progress = { novels.onlineProgress(it)?.percentage },
        bind = { work ->
            directory.reset(work?.seriesId?.takeIf { it > 0L })
            bind(work)
        },
        extras = { work, _ -> launch { refreshAuthor(work) } },
        loadSeries = { _, id ->
            val page = series.novel(id)
            currentCoroutineContext().ensureActive()
            directory.rememberFirstPage(id, page)
            DetailSeries(page.novel_series_detail?.watchlist_added, page.items.map { it.work() })
        },
    )
    val exportState = records.exports(uiState.map { it.work?.id to it.work?.seriesId }.distinctUntilChanged())
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NovelExports())

    init { startDetail() }

    private val downloadOwner = session.loggedInUid

    fun export(formatName: String, selected: SeriesSelection<Novel>?) {
        val detail = uiState.value.source ?: return
        if (selected != null && directory.anchorFor(selected) == null) return
        val current = this.detail.currentCheck()
        val exports = exportState.value.forSelection(detail.id, detail.series?.id)
        viewModelScope.launch {
            val message = downloads.submitExport(
                detail, selected, formatName, downloadOwner, exports, CoreR.string.core_msg_export_queued,
            )
            if (message != null && current()) trySendMessage(message)
        }
    }
}
