package com.pixiv.reader.feature.bookmark

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.BookmarkTag
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.network.download.IllustDownloadEnqueuer
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.message.MessageViewModel
import com.pixiv.reader.core.network.paging.PagedState
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.pixiv.reader.core.common.R as CoreR

internal suspend fun unbookmarkIllusts(
    ids: Set<Long>,
    toggle: suspend (Long, Boolean) -> Result<Unit>,
): Int = ids.count { toggle(it, false).isSuccess }

internal suspend fun editBookmarksBatch(
    ids: Set<Long>,
    edit: suspend (Long) -> Unit,
): Int {
    var succeeded = 0
    for (id in ids) {
        val ok = try {
            edit(id)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
        if (ok) succeeded++
    }
    return succeeded
}

enum class BookmarkType(@param:StringRes val labelRes: Int) {
    ILLUST(R.string.bookmark_type_illust),
    NOVEL(R.string.bookmark_type_novel),
}

enum class BookmarkRestrict(val apiValue: String, @param:StringRes val labelRes: Int) {
    PUBLIC("public", R.string.bookmark_restrict_public),
    PRIVATE("private", R.string.bookmark_restrict_private),
}

/**
 * 收藏列表：插画/小说 + 公开/私密 + 标签筛选 + 分页，数据源为当前登录用户。
 * 路由参数 `?type=illust|novel&tag=xxx` 从收藏标签页跳入时可预选中。
 */
@HiltViewModel
class BookmarkViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pixivRepository: PixivRepository,
    private val favoriteActions: FavoriteActions,
    private val illustDownloadEnqueuer: IllustDownloadEnqueuer,
) : MessageViewModel() {

    private val uid: Long = pixivRepository.pixivApi.session.loggedInUid

    private val _type = MutableStateFlow(BookmarkType.ILLUST)
    val type: StateFlow<BookmarkType> = _type.asStateFlow()

    private val _restrict = MutableStateFlow(BookmarkRestrict.PUBLIC)
    val restrict: StateFlow<BookmarkRestrict> = _restrict.asStateFlow()

    private val _tags = MutableStateFlow<List<BookmarkTag>>(emptyList())
    val tags: StateFlow<List<BookmarkTag>> = _tags.asStateFlow()

    private val _selectedTag = MutableStateFlow<String?>(null)
    val selectedTag: StateFlow<String?> = _selectedTag.asStateFlow()

    private val _isBatchOperating = MutableStateFlow(false)
    val isBatchOperating: StateFlow<Boolean> = _isBatchOperating.asStateFlow()

    // 跨页重复作品 ID 会让瀑布流撞 key 崩溃，按 id 去重
    val illustPaged = PagedState<Illust>(keySelector = { it.id })
    val novelPaged = PagedState<Novel>(keySelector = { it.id })

    private var tagsJob: Job? = null
    private val pendingFavorites = mutableSetOf<Pair<BookmarkType, Long>>()

    init {
        val initType = when (savedStateHandle.get<String>("type")) {
            "novel" -> BookmarkType.NOVEL
            else -> BookmarkType.ILLUST
        }
        _type.value = initType
        _selectedTag.value = savedStateHandle.get<String>("tag")
        loadTags()
        loadList(initType)
    }

    fun selectType(type: BookmarkType) {
        if (_type.value == type) return
        // 旧类型的标签不能用于新列表的查询。
        _type.value = type
        _selectedTag.value = null
        _tags.value = emptyList()
        loadTags()
        loadList(type)
    }

    fun selectRestrict(restrict: BookmarkRestrict) {
        if (_restrict.value == restrict) return
        _restrict.value = restrict
        _selectedTag.value = null
        _tags.value = emptyList()
        loadTags()
        loadList(_type.value)
    }

    fun selectTag(tag: String?) {
        if (_selectedTag.value == tag) return
        _selectedTag.value = tag
        loadList(_type.value)
    }

    private fun loadTags() {
        // 保存请求所属的类型与可见性，旧请求完成时不得覆盖新标签。
        tagsJob?.cancel()
        val type = _type.value
        val restrict = _restrict.value.apiValue
        tagsJob = viewModelScope.launch {
            try {
                val tags = when (type) {
                    BookmarkType.ILLUST -> pixivRepository.api.getIllustBookmarkTags(uid, restrict).tags
                    BookmarkType.NOVEL -> pixivRepository.api.getNovelBookmarkTags(uid, restrict).tags
                }
                ensureActive()
                _tags.value = tags
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 标签请求失败不阻断收藏列表的独立加载。
            }
        }
    }

    /**
     * preserveItems：收藏动作完成后保留现有卡片，直到新数据返回（切标签/切类型时强制 reset）。
     */
    private fun loadList(type: BookmarkType, preserveItems: Boolean = false) {
        val tag = _selectedTag.value
        val restrict = _restrict.value.apiValue
        viewModelScope.launch {
            // 切标签或与在途请求冲突时作废旧游标与旧结果。
            val paged = if (type == BookmarkType.ILLUST) illustPaged else novelPaged
            if (!preserveItems || paged.isLoading.value || paged.isLoadingMore.value) paged.reset()
            when (type) {
                BookmarkType.ILLUST -> {
                    illustPaged.loadInitial(
                        fetch = { pixivRepository.api.getUserBookmarkedIllusts(uid, restrict, tag) },
                        fetchNext = { pixivRepository.api.getNextIllusts(it) },
                    )
                }
                BookmarkType.NOVEL -> {
                    novelPaged.loadInitial(
                        fetch = { pixivRepository.api.getUserBookmarkedNovels(uid, restrict, tag) },
                        fetchNext = { pixivRepository.api.getNextNovels(it) },
                    )
                }
            }
        }
    }

    fun retry(type: BookmarkType) {
        if (_type.value != type) return
        val paged = if (type == BookmarkType.ILLUST) illustPaged else novelPaged
        // 与触底加载分开，首屏失败时重新建立游标。
        if (!paged.isLoading.value) loadList(type)
    }

    fun loadMore(type: BookmarkType) {
        if (_type.value != type) return
        viewModelScope.launch {
            when (type) {
                BookmarkType.ILLUST -> illustPaged.loadMore()
                BookmarkType.NOVEL -> novelPaged.loadMore()
            }
        }
    }

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        toggleFavorite(BookmarkType.ILLUST, illustId, nowFavorite)

    fun toggleNovelFavorite(novelId: Long, nowFavorite: Boolean) =
        toggleFavorite(BookmarkType.NOVEL, novelId, nowFavorite)

    fun downloadSelectedIllusts(selectedIds: Set<Long>) {
        if (selectedIds.isEmpty()) return
        val targets = illustPaged.items.value.filter { it.id in selectedIds }
        if (targets.isEmpty()) return
        viewModelScope.launch {
            val result = illustDownloadEnqueuer.enqueue(targets)
            if (result.enqueued > 0) {
                sendMessage(
                    UiMessage(
                        CoreR.string.core_msg_batch_selected_enqueued,
                        listOf(result.enqueued),
                        MessageType.SUCCESS,
                    ),
                )
            } else {
                sendMessage(UiMessage(CoreR.string.core_msg_batch_selected_all_done))
            }
        }
    }

    fun batchUnbookmark(
        type: BookmarkType,
        selectedIds: Set<Long>,
        onDone: () -> Unit = {},
    ) {
        if (selectedIds.isEmpty() || _isBatchOperating.value) return
        viewModelScope.launch {
            _isBatchOperating.value = true
            try {
                val succeeded = unbookmarkIllusts(selectedIds) { id, target ->
                    when (type) {
                        BookmarkType.ILLUST -> favoriteActions.toggleIllustFavorite(id, nowFavorite = target)
                        BookmarkType.NOVEL -> favoriteActions.toggleNovelFavorite(id, nowFavorite = target)
                    }
                }
                if (succeeded > 0) {
                    loadTags()
                    loadList(type)
                    sendMessage(
                        UiMessage(
                            R.string.bookmark_batch_removed,
                            listOf(succeeded),
                            MessageType.SUCCESS,
                        ),
                    )
                    onDone()
                } else {
                    sendMessage(UiMessage(R.string.bookmark_batch_failed, type = MessageType.ERROR))
                }
            } finally {
                _isBatchOperating.value = false
            }
        }
    }

    fun batchEditBookmarks(
        type: BookmarkType,
        selectedIds: Set<Long>,
        restrict: String,
        tags: List<String>,
        onDone: () -> Unit = {},
    ) {
        if (selectedIds.isEmpty() || _isBatchOperating.value) return
        viewModelScope.launch {
            _isBatchOperating.value = true
            try {
                val succeeded = editBookmarksBatch(selectedIds) { id ->
                    when (type) {
                        BookmarkType.ILLUST -> pixivRepository.api.bookmarkIllust(id, restrict, tags)
                        BookmarkType.NOVEL -> pixivRepository.api.bookmarkNovel(id, restrict, tags)
                    }
                }
                if (succeeded > 0) {
                    loadTags()
                    loadList(type)
                    sendMessage(
                        UiMessage(
                            R.string.bookmark_batch_updated,
                            listOf(succeeded),
                            MessageType.SUCCESS,
                        ),
                    )
                    onDone()
                } else {
                    sendMessage(UiMessage(R.string.bookmark_batch_failed, type = MessageType.ERROR))
                }
            } finally {
                _isBatchOperating.value = false
            }
        }
    }

    private fun toggleFavorite(type: BookmarkType, id: Long, nowFavorite: Boolean) {
        // 同一作品的收藏请求串行化，避免多个结果反向覆盖。
        val pending = type to id
        if (!pendingFavorites.add(pending)) return
        val removedIllust = if (!nowFavorite && type == BookmarkType.ILLUST) {
            val list = illustPaged.items.value
            val idx = list.indexOfFirst { it.id == id }
            if (idx >= 0) idx to list[idx] else null
        } else null
        val removedNovel = if (!nowFavorite && type == BookmarkType.NOVEL) {
            val list = novelPaged.items.value
            val idx = list.indexOfFirst { it.id == id }
            if (idx >= 0) idx to list[idx] else null
        } else null
        // 乐观移出当前列表条目，不重拉第 1 页丢分页游标
        if (removedIllust != null) illustPaged.updateItems { it.filterNot { item -> item.id == id } }
        if (removedNovel != null) novelPaged.updateItems { it.filterNot { item -> item.id == id } }
        val currentRestrict = _restrict.value.apiValue
        val currentTag = _selectedTag.value

        viewModelScope.launch {
            try {
                val result = when (type) {
                    BookmarkType.ILLUST -> favoriteActions.toggleIllustFavorite(id, nowFavorite)
                    BookmarkType.NOVEL -> favoriteActions.toggleNovelFavorite(id, nowFavorite)
                }
                result.onSuccess {
                    if (!nowFavorite && (removedIllust != null || removedNovel != null)) {
                        trySendMessage(
                            UiMessage(
                                res = CoreR.string.core_msg_unbookmarked,
                                type = MessageType.INFO,
                                actionRes = CoreR.string.core_action_undo,
                                onAction = {
                                    viewModelScope.launch {
                                        val tags = listOfNotNull(currentTag)
                                        val restoreResult = when (type) {
                                            BookmarkType.ILLUST -> favoriteActions.toggleIllustFavorite(
                                                id,
                                                nowFavorite = true,
                                                restrict = currentRestrict,
                                                tags = tags,
                                            )
                                            BookmarkType.NOVEL -> favoriteActions.toggleNovelFavorite(
                                                id,
                                                nowFavorite = true,
                                                restrict = currentRestrict,
                                                tags = tags,
                                            )
                                        }
                                        restoreResult.onSuccess {
                                            removedIllust?.let { (idx, item) ->
                                                illustPaged.updateItems { list ->
                                                    if (list.any { it.id == item.id }) list
                                                    else list.toMutableList().apply { add(idx.coerceIn(0, size), item) }
                                                }
                                            }
                                            removedNovel?.let { (idx, item) ->
                                                novelPaged.updateItems { list ->
                                                    if (list.any { it.id == item.id }) list
                                                    else list.toMutableList().apply { add(idx.coerceIn(0, size), item) }
                                                }
                                            }
                                        }
                                    }
                                },
                            ),
                        )
                    }
                }.onFailure {
                    // 失败回滚列表项并弹错误提示
                    removedIllust?.let { (idx, item) ->
                        illustPaged.updateItems { list ->
                            if (list.any { it.id == item.id }) list
                            else list.toMutableList().apply { add(idx.coerceIn(0, size), item) }
                        }
                    }
                    removedNovel?.let { (idx, item) ->
                        novelPaged.updateItems { list ->
                            if (list.any { it.id == item.id }) list
                            else list.toMutableList().apply { add(idx.coerceIn(0, size), item) }
                        }
                    }
                    trySendMessage(
                        UiMessage(CoreR.string.core_msg_action_failed, listOf(it.message.orEmpty()), MessageType.ERROR),
                    )
                }
            } finally {
                pendingFavorites.remove(pending)
            }
        }
    }
}
