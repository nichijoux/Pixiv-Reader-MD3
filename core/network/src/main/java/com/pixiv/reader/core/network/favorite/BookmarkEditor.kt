package com.pixiv.reader.core.network.favorite

import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.interaction.BookmarkEdits
import com.pixiv.api.network.AppApi
import com.pixiv.api.PixivConstants
import com.pixiv.api.model.BookmarkTag
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 收藏编辑状态机（随宿主 VM 生命周期销毁）：管理公开/私密与标签选择。
 * pixiv 的 public/private 标签目录相互独立，切换可见性会重拉目录；重复 add 即更新收藏设置。
 */
class BookmarkEditor(
    private val scope: CoroutineScope,
    private val currentApi: () -> AppApi,
    private val favorites: FavoriteActions,
    private val targetType: String,
    private val targetId: () -> Long,
    private val uid: () -> Long,
    private val defaultRestrict: () -> String = { PixivConstants.RESTRICT_PUBLIC },
) {
    private val targetKey get() = "$targetType:${targetId()}"
    private val edits = BookmarkEdits({ targetKey }, favorites::interactionVersion)
    val state = edits.state
    private var wasBookmarked = false

    private val api get() = currentApi()

    private val _isOpen = MutableStateFlow(false)
    val isOpen: StateFlow<Boolean> = _isOpen.asStateFlow()

    /** 已提交生效的可见性，仅在详情加载或保存成功后更新。 */
    private val _committedRestrict = MutableStateFlow(PixivConstants.RESTRICT_PUBLIC)
    val committedRestrict: StateFlow<String> = _committedRestrict.asStateFlow()

    private val _allTags = MutableStateFlow<List<BookmarkTag>>(emptyList())
    val allTags: StateFlow<List<BookmarkTag>> = _allTags.asStateFlow()

    private val _tagsLoading = MutableStateFlow(false)
    val tagsLoading: StateFlow<Boolean> = _tagsLoading.asStateFlow()

    private var targetLoadJob: Job? = null
    private val _loadFailed = MutableStateFlow(false)
    val loadFailed = _loadFailed.asStateFlow()
    private var tagsJob: Job? = null
    private var tagsGeneration = 0L

    internal fun observeConfirmedEdits() {
        scope.launch {
            favorites.bookmarks.confirmed.map { it[targetKey] }.distinctUntilChanged().collect { confirmed ->
                if (confirmed == null || !edits.current) return@collect
                _committedRestrict.value = confirmed.restrict
                if (!state.value.saving && (!_isOpen.value || state.value.revision == 0L)) {
                    onTargetLoaded(true)
                }
            }
        }
    }

    fun open() {
        if (!edits.current) return
        _isOpen.value = true
        if (_loadFailed.value) retry()
        else if (state.value.ready && _allTags.value.isEmpty()) loadTags()
    }

    fun close() {
        _isOpen.value = false
    }

    fun setRestrict(privateOnly: Boolean) {
        if (privateOnly == state.value.draft.privateOnly || !state.value.ready) return
        edits.change { it.copy(privateOnly = privateOnly) }
        _allTags.value = emptyList()
        loadTags()
    }

    fun toggleTag(name: String) = edits.change { it.toggle(name) }

    fun createTag(name: String) = edits.change { it.create(name) }

    fun onTargetLoaded(isBookmarked: Boolean) {
        // 同页心形在网络成功前已经点亮，不可用乐观值覆盖当前编辑。
        if (edits.current && (state.value.saving || _isOpen.value && state.value.revision > 0)) return
        targetLoadJob?.cancel()
        tagsJob?.cancel()
        ++tagsGeneration
        wasBookmarked = isBookmarked
        val fallbackRestrict = defaultRestrict()
        val confirmed = if (isBookmarked) favorites.bookmarks.confirmed.value[targetKey] else null
        edits.begin(isBookmarked, fallbackRestrict == PixivConstants.RESTRICT_PRIVATE, confirmed)
        _tagsLoading.value = false
        _loadFailed.value = false
        _committedRestrict.value = confirmed?.restrict ?: fallbackRestrict
        _allTags.value = emptyList()
        if (!state.value.ready) retry() else if (_isOpen.value) loadTags()
    }

    fun retry() {
        if (!edits.current || state.value.ready) return
        targetLoadJob?.cancel()
        val requestedId = targetId()
        val opening = state.value.opening
        _loadFailed.value = false
        targetLoadJob = scope.launch {
            try {
                edits.restore {
                    val resp = if (targetType == "illust") api.getIllustBookmarkDetail(requestedId)
                    else api.getNovelBookmarkDetail(requestedId)
                    val detail = requireNotNull(resp.bookmark_detail)
                    BookmarkDraft(detail.restrict == PixivConstants.RESTRICT_PRIVATE, detail.tags.mapNotNull { it.name })
                }
                _committedRestrict.value = state.value.draft.restrict
                if (_isOpen.value) loadTags()
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 旧标签未读到时不能用默认值覆盖现有收藏。
            } finally {
                if (opening == state.value.opening) _loadFailed.value = !state.value.ready
            }
        }
    }

    suspend fun save(): Result<Unit> {
        val requestedId = targetId()
        val submitted = state.value.draft
        return try {
            val consume = edits.save { draft ->
                if (targetType == "illust") {
                    favorites.toggleIllustFavorite(requestedId, true, draft.restrict, draft.tags, wasBookmarked)
                } else {
                    favorites.toggleNovelFavorite(requestedId, true, draft.restrict, draft.tags, wasBookmarked)
                }.getOrThrow()
            }
            if (!consume) throw CancellationException("Bookmark draft changed")
            _committedRestrict.value = submitted.restrict
            wasBookmarked = true
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }

    private val BookmarkDraft.restrict: String
        get() = if (privateOnly) PixivConstants.RESTRICT_PRIVATE else PixivConstants.RESTRICT_PUBLIC

    private fun loadTags() {
        val owner = uid()
        val restrict = state.value.draft.restrict
        val source = favorites.interactionVersion()
        if (owner <= 0L) return
        tagsJob?.cancel()
        val gen = ++tagsGeneration
        tagsJob = scope.launch {
            _tagsLoading.value = true
            try {
                val resp = if (targetType == "illust") {
                    api.getIllustBookmarkTags(owner, restrict)
                } else {
                    api.getNovelBookmarkTags(owner, restrict)
                }
                if (gen == tagsGeneration && edits.current && source == favorites.interactionVersion()) {
                    _allTags.value = resp.tags
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // 标签目录失败静默，保留手动新建标签能力
            } finally {
                if (gen == tagsGeneration) _tagsLoading.value = false
            }
        }
    }
}
