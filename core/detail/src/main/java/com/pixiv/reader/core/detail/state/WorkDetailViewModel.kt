package com.pixiv.reader.core.detail.state

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.common.model.optional
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.network.favorite.BookmarkEditorFactory
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

abstract class WorkDetailViewModel<T : Any>(
    private val novel: Boolean,
    private val authors: UserRepository,
    editors: BookmarkEditorFactory,
    protected val favorites: FavoriteActions,
) : MessageViewModel() {
    abstract val detail: DetailController<T>
    val uiState get() = detail.state
    private val bookmarks = if (novel) favorites.novelBookmarks else favorites.illustBookmarks
    private val watches = if (novel) favorites.novelWatchlist else favorites.mangaWatchlist
    private val bookmark = MutableStateFlow(ToggleUiState.OFF)
    private val author = MutableStateFlow(ToggleUiState.OFF)
    private val watch = MutableStateFlow(ToggleUiState.OFF)
    private val saving = MutableStateFlow(false)
    val bookmarkState = bookmark.asStateFlow()
    val authorFollowState = author.asStateFlow()
    val watchlistState = watch.asStateFlow()
    val isEditorSaving = saving.asStateFlow()
    val bookmarkEditor by lazy {
        editors.create(viewModelScope, if (novel) "novel" else "illust") { uiState.value.id }
    }

    protected fun startDetail() {
        viewModelScope.launch {
            combine(uiState, bookmarks) { state, map -> state.work?.id?.let { it to map[it] } }
                .distinctUntilChanged().collect { entry ->
                    val enabled = entry?.second ?: return@collect
                    if (entry.first == uiState.value.id && !bookmark.value.inFlight && bookmark.value.isOn != enabled) {
                        bookmark.value = ToggleUiState.from(enabled)
                        bookmarkEditor.onTargetLoaded(enabled)
                    }
                }
        }
        observeToggle(uiState.map { it.work?.creator?.id }, favorites.followStates, author)
        viewModelScope.launch {
            combine(uiState, watches) { state, map ->
                state.work?.seriesId?.let { id -> map[id] ?: state.series?.watching?.let(ToggleUiState::from) }
            }.distinctUntilChanged().collect { if (it != null) watch.value = it }
        }
        load()
    }

    protected fun bind(work: Work?) {
        if (work == null) {
            bookmarkEditor.close()
            saving.value = false
        }
        val enabled = work?.let { bookmarks.value[it.id] ?: it.bookmarked } == true
        bookmark.value = ToggleUiState.from(enabled)
        author.value = favorites.followStates.value[work?.creator?.id] ?: ToggleUiState.from(work?.creator?.followed == true)
        watch.value = watches.value[work?.seriesId] ?: ToggleUiState.OFF
        if (work != null && bookmarks.value[work.id] == null) {
            if (novel) favorites.setNovelBookmarkState(work.id, enabled) else favorites.setIllustBookmarkState(work.id, enabled)
        }
        bookmarkEditor.onTargetLoaded(enabled)
    }

    protected suspend fun refreshAuthor(work: Work) {
        val id = work.creator.id.takeIf { it > 0 } ?: return
        val connected = favorites.connectionCheck()
        val followed = optional { authors.followed(id) } ?: return
        kotlinx.coroutines.currentCoroutineContext().ensureActive()
        if (connected() && uiState.value.work?.creator?.id == id) author.value = favorites.setUserFollowState(id, followed)
    }

    fun failure(error: Exception) = if (novel) {
        loadFailureMessage(error, CoreR.string.core_novel_load_failed_reason, CoreR.string.core_novel_load_failed)
    } else {
        loadFailureMessage(error, CoreR.string.core_illust_load_failed_reason, CoreR.string.core_illust_load_failed)
    }

    fun switchTo(id: Long) = detail.switchTo(id)
    fun load() = detail.reload()

    fun toggleFollowAuthor() {
        val id = uiState.value.work?.creator?.id?.takeIf { it > 0 } ?: return
        runToggle(author, CoreR.string.core_msg_followed_author, CoreR.string.core_msg_unfollowed,
            isCurrent = detail.currentCheck()) { favorites.toggleFollowUser(id, it) }
    }

    fun toggleWatchlist() {
        val id = uiState.value.work?.seriesId?.takeIf { it > 0 } ?: return
        runToggle(watch, CoreR.string.core_msg_watching_added, CoreR.string.core_msg_watching_removed,
            isCurrent = detail.currentCheck()) {
            if (novel) favorites.toggleNovelWatchlist(id, it) else favorites.toggleMangaWatchlist(id, it)
        }
    }

    fun toggleBookmark() {
        val id = uiState.value.work?.id ?: return
        val current = detail.currentCheck()
        runToggle(bookmark, if (novel) CoreR.string.core_msg_bookmarked else null,
            if (novel) CoreR.string.core_msg_unbookmarked else null, isCurrent = current,
        ) { target ->
            val result = if (novel) favorites.toggleNovelFavorite(id, target) else favorites.toggleIllustFavorite(id, target)
            result.onSuccess { if (current()) bookmarkEditor.onTargetLoaded(target) }
        }
    }

    fun saveBookmarkEditor() {
        runActionNotified(saving, CoreR.string.core_msg_bookmark_updated, {
            bookmark.value = ToggleUiState.ON
            bookmarkEditor.close()
        }, isCurrent = detail.currentCheck()) { bookmarkEditor.save() }
    }
}
