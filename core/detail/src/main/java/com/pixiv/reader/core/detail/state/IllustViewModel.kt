package com.pixiv.reader.core.detail.state

import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.ui.state.pageBatch
import com.pixiv.reader.shared.Kind
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.download.IllustDownloadLauncher
import com.pixiv.reader.core.network.favorite.BookmarkEditorFactory
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.network.model.bestCoverUrl
import com.pixiv.api.auth.SessionManager
import com.pixiv.reader.core.data.IllustRepository
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.data.SeriesRepository
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import com.pixiv.reader.core.network.ugoira.UgoiraFrame
import com.pixiv.reader.core.network.ugoira.UgoiraState
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@HiltViewModel
class IllustViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val illustrations: IllustRepository,
    private val session: SessionManager,
    authors: UserRepository,
    private val series: SeriesRepository,
    editors: BookmarkEditorFactory,
    private val ugoiraLoader: UgoiraLoader,
    private val downloads: IllustDownloadLauncher,
    favoriteActions: FavoriteActions,
) : WorkDetailViewModel<Illust>(false, authors, editors, favoriteActions) {

    val illustId: Long = savedStateHandle.get<Long>("illustId") ?: 0L

    val browseSession by lazy { com.pixiv.reader.core.ui.component.detail.IllustBrowseSessionStore.consumeFor(illustId) }

    private val _ugoiraState = MutableStateFlow<UgoiraState<List<UgoiraFrame>>>(UgoiraState.Idle)
    val ugoiraState = _ugoiraState.asStateFlow()
    val related = RelatedWorks(viewModelScope, Illust::id, { filter, item -> filter.content.accepts(item) }) { id, cursor ->
        illustrations.related(id, cursor).pageBatch()
    }
    override val detail = DetailController(
        scope = viewModelScope, initialId = illustId, initialType = "illust",
        fetch = illustrations::detail, project = { it.work().copy(captionHtml = it.caption) },
        rememberVisit = { illustrations.recordVisit(it) }, related = related,
        loadSeries = { _, id -> DetailSeries(series.manga(id).illust_series_detail?.watchlist_added) },
        sizes = illustrations::detailSizes, cacheLimit = 12,
        bind = {
            if (it == null) _ugoiraState.value = UgoiraState.Idle
            bind(it)
        },
        extras = { work, cached ->
            if (!cached) launch { refreshAuthor(work) }
            if (work.kind == Kind.UGOIRA) launch { loadUgoira(work.id) }
        },
    )

    init { startDetail() }

    private suspend fun loadUgoira(requestedId: Long) {
        val scope = CoroutineScope(currentCoroutineContext())
        _ugoiraState.value = UgoiraState.Loading(0f)
        try {
            val frames = ugoiraLoader.prepare(requestedId) { progress ->
                // 回调来自 IO；纳入同一任务后，切换作品会取消正在排队的进度更新。
                scope.launch {
                    if (_ugoiraState.value is UgoiraState.Loading) {
                        _ugoiraState.value = UgoiraState.Loading(progress)
                    }
                }
            }
            scope.ensureActive()
            _ugoiraState.value = if (frames.isNullOrEmpty()) UgoiraState.Failed else UgoiraState.Ready(frames)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "加载插画动图失败", e)
            if (scope.isActive) _ugoiraState.value = UgoiraState.Failed
        }
    }

    fun toggleRelatedFavorite(targetId: Long, nowFavorite: Boolean) {
        favorites.toggleIllustFavoriteSilent(viewModelScope, targetId, nowFavorite)
    }

    fun download(ugoiraFormat: UgoiraExportFormat = UgoiraExportFormat.MP4) {
        // 固定目标及详情快照，避免切换右栏后下载记录写到其他作品。
        val targetId = uiState.value.id
        if (targetId <= 0L) return
        val illust = uiState.value.source
        val isGif = illust?.isGif() == true
        val targetType = if (isGif) "ugoira" else "illust"
        val format = if (isGif) ugoiraFormat.format else ""
        val ownerUid = session.loggedInUid
        val pending = DownloadEntryEntity(
            targetId = targetId,
            targetType = targetType,
            title = illust?.title,
            coverUrl = illust?.bestCoverUrl,
            format = format,
            pageCount = illust?.page_count ?: 0,
            width = illust?.width ?: 0,
            height = illust?.height ?: 0,
            status = DownloadEntryEntity.STATUS_PENDING,
            activeBatchId = null,
            authorId = illust?.user?.id?.takeIf { it > 0L },
            authorName = illust?.user?.name,
        )
        viewModelScope.launch {
            try {
                val message = if (downloads.enqueue(pending, ownerUid)) {
                    CoreR.string.core_illust_download_started
                } else {
                    CoreR.string.core_msg_batch_selected_all_done
                }
                sendMessage(UiMessage(message))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "插画下载入队失败", e)
                sendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(e.message.orEmpty())))
            }
        }
    }

    private companion object {
        const val TAG = "IllustViewModel"
    }
}
