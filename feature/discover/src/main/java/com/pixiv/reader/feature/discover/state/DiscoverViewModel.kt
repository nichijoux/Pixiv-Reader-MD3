package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.interaction.BatchOperation
import com.pixiv.reader.core.interaction.SelectionBatch
import com.pixiv.reader.core.interaction.UndoHistory
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.reader.shared.SearchOptions
import com.pixiv.reader.core.network.search.searchChoices
import com.pixiv.api.model.TrendingTag
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.parse.PixivUrlParser
import com.pixiv.reader.core.database.dao.SearchHistoryDao
import com.pixiv.reader.core.database.entity.SearchHistoryEntity
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.IllustDownloadEnqueuer
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.feed.homeTags
import com.pixiv.reader.core.network.search.fetchIllustPage
import com.pixiv.reader.core.network.search.fetchNovelPage
import com.pixiv.reader.core.network.search.fetchUserPage
import com.pixiv.reader.core.network.search.suggestTagNames
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class DiscoverViewModel @Inject constructor(
    private val pixivRepository: PixivRepository,
    private val searchHistoryDao: SearchHistoryDao,
    private val userPreferences: UserPreferences,
    private val favoriteActions: FavoriteActions,
    private val illustDownloadEnqueuer: IllustDownloadEnqueuer,
) : MessageViewModel() {

    companion object {
        private const val HOT_TAGS_TTL_MS = 24L * 60 * 60 * 1000
    }

    private val _batchSaving = MutableStateFlow(false)
    val batchSaving = _batchSaving.asStateFlow()
    private val _hotTags = MutableStateFlow<List<TrendingTag>>(emptyList())
    val hotTags: StateFlow<List<TrendingTag>> = _hotTags.asStateFlow()

    private val gson = Gson()
    private val savedSearchType = object : TypeToken<List<SavedSearch>>() {}.type
    private val savedUndo = UndoHistory<SavedSearch>(favoriteActions::interactionVersion)
    internal val savedSearches = userPreferences.savedSearches
        .map(::decodeSavedSearches)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val searchHistory: StateFlow<List<SearchHistoryEntity>> =
        searchHistoryDao.observeRecent(20)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val choices = MutableStateFlow(SearchOptions())
    val options = choices.asStateFlow()

    // 跨页重复 ID 会导致列表 key 冲突；用户预览缺失 user 时返回 null 避免误去重
    val illustPaged = PagedState<Illust>(keySelector = { it.id })
    val novelPaged = PagedState<Novel>(keySelector = { it.id })
    val userPaged = PagedState<UserPreview>(keySelector = { it.user?.id })

    val session = SearchSession(
        launch = { task -> viewModelScope.launch { task() } },
        premium = pixivRepository.pixivApi.session.isPremium,
        dateRange = { durationRange(it) },
        source = { plan ->
            val request = plan.toRequest()
            when (plan.type) {
                SearchType.ILLUST -> illustPaged.searchPage(plan) { pixivRepository.api.fetchIllustPage(request, it) }
                SearchType.NOVEL -> novelPaged.searchPage(plan) { pixivRepository.api.fetchNovelPage(request, it) }
                SearchType.USER -> userPaged.searchPage(plan) { pixivRepository.api.fetchUserPage(plan.rawWord, it) }
            }
        },
        isLink = { PixivUrlParser.parse(it) != null },
        suggest = { pixivRepository.api.suggestTagNames(it) },
        record = ::recordHistory,
        persist = ::saveFilters,
    )

    init {
        loadHotTags()
        loadOptions()
        loadSavedFilters()
    }

    private fun saveFilters(value: SearchFilters) {
        viewModelScope.launch {
            runCatching {
                userPreferences.setSearchFilterSort(value.sort)
                userPreferences.setSearchFilterTarget(value.searchTarget)
                userPreferences.setSearchFilterBookmarkMin(value.bookmarkNumMin ?: 0)
                userPreferences.setSearchFilterKeywordUsers(value.keywordUsersBucket ?: 0)
                userPreferences.setSearchFilterAiType(value.aiType.wire)
            }
        }
    }

    internal fun setSearchSaved(search: SavedSearch, saved: Boolean) {
        updateSavedSearch(search, saved, undo = null)
    }

    private fun updateSavedSearch(search: SavedSearch, saved: Boolean, undo: (() -> Boolean)?) {
        viewModelScope.launch {
            try {
                var restore: (() -> Boolean)? = null
                userPreferences.updateSavedSearches { raw ->
                    val before = decodeSavedSearches(raw)
                    if (undo != null && !undo()) return@updateSavedSearches raw ?: "[]"
                    val after = before.withSavedSearch(search, saved, restoring = undo != null)
                    if (after == before) return@updateSavedSearches raw ?: "[]"
                    if (saved) savedUndo.invalidate(search) else restore = savedUndo.issue(search)
                    gson.toJson(after, savedSearchType)
                }
                restore?.let { current ->
                    sendMessage(
                        UiMessage(
                            res = R.string.search_saved_removed_msg,
                            args = listOf(search.keyword),
                            type = MessageType.INFO,
                            actionRes = CoreR.string.core_action_undo,
                            onAction = { updateSavedSearch(search, true, undo = current) },
                        ),
                    )
                }
            } catch (e: java.io.IOException) {
                android.util.Log.w("DiscoverViewModel", "保存常用搜索失败", e)
            }
        }
    }

    private fun decodeSavedSearches(raw: String?): List<SavedSearch> =
        decodeSearchHistory(raw, gson)

    private fun loadSavedFilters() {
        viewModelScope.launch {
            val sort = runCatching { userPreferences.searchFilterSort.first() }.getOrDefault("popular_desc")
            val target = runCatching { userPreferences.searchFilterTarget.first() }
                .getOrDefault("partial_match_for_tags")
            val bookmarkMin = runCatching { userPreferences.searchFilterBookmarkMin.first() }.getOrDefault(0)
            val keywordUsers = runCatching { userPreferences.searchFilterKeywordUsers.first() }.getOrDefault(0)
            val aiType = AiFilter.fromWire(runCatching { userPreferences.searchFilterAiType.first() }.getOrDefault(0))
            session.restore(
                SearchFilters(
                    sort = sort,
                    searchTarget = target.takeIf { it in ALL_SEARCH_TARGETS } ?: "partial_match_for_tags",
                    bookmarkNumMin = bookmarkMin.takeIf { it > 0 },
                    keywordUsersBucket = keywordUsers.takeIf { it > 0 },
                    aiType = aiType,
                ),
            )
        }
    }

    private fun loadOptions() {
        viewModelScope.launch {
            runCatching { pixivRepository.api.searchChoices() }.onSuccess { choices.value = it }
        }
    }

    private fun recordHistory(keyword: String) {
        viewModelScope.launch {
            runCatching {
                searchHistoryDao.replaceTop(SearchHistoryEntity(keyword = keyword))
            }
        }
    }

    fun removeHistory(entity: SearchHistoryEntity) {
        viewModelScope.launch {
            runCatching { searchHistoryDao.delete(entity) }.onSuccess {
                sendMessage(
                    UiMessage(
                        res = R.string.search_history_deleted_msg,
                        args = listOf(entity.keyword),
                        type = MessageType.INFO,
                        actionRes = CoreR.string.core_action_undo,
                        onAction = { restoreHistory(listOf(entity)) },
                    ),
                )
            }
        }
    }

    fun toggleFollowUser(userId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, userId, nowFollowed)

    fun toggleNovelFavorite(novelId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleNovelFavoriteSilent(viewModelScope, novelId, nowFavorite)

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleIllustFavoriteSilent(viewModelScope, illustId, nowFavorite)

    fun clearHistory() {
        viewModelScope.launch {
            val snapshot = runCatching { searchHistoryDao.takeAll() }.getOrDefault(emptyList())
            if (snapshot.isEmpty()) return@launch
            sendMessage(
                UiMessage(
                    res = R.string.search_history_cleared_msg,
                    args = listOf(snapshot.size),
                    type = MessageType.INFO,
                    actionRes = CoreR.string.core_action_undo,
                    onAction = { restoreHistory(snapshot) },
                ),
            )
        }
    }

    private fun restoreHistory(snapshot: List<SearchHistoryEntity>) {
        viewModelScope.launch { runCatching { searchHistoryDao.restoreRemoved(snapshot) } }
    }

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

    fun batchBookmarkSelected(type: SearchType, selectedIds: Set<Long>, onRemaining: (Set<Long>) -> Unit) {
        if (selectedIds.isEmpty() || type == SearchType.USER || !_batchSaving.compareAndSet(false, true)) return
        val batch = SelectionBatch(selectedIds, BatchOperation.ADD, favoriteActions::interactionVersion)
        val illust = type == SearchType.ILLUST
        val overrides = if (illust) favoriteActions.illustBookmarks else favoriteActions.novelBookmarks
        val initial = if (illust) illustPaged.items.value.associate { it.id to it.is_bookmarked }
        else novelPaged.items.value.associate { it.id to it.is_bookmarked }
        val restrict = favoriteActions.defaultBookmarkRestrict
        viewModelScope.launch {
            try {
                val result = batch.run(bookmarked = { id ->
                    overrides.value[id] ?: initial[id] ?: run {
                        val detail = favoriteActions.bookmarkDetail(id, illust)
                        overrides.value[id] ?: requireNotNull(detail).is_bookmarked
                    }
                }) { id, value ->
                    val target = requireNotNull(value)
                    val write = if (illust) favoriteActions.toggleIllustFavorite(id, target, restrict)
                    else favoriteActions.toggleNovelFavorite(id, target, restrict)
                    write.getOrThrow()
                }
                onRemaining(result.failed)
                if (result.succeeded.isNotEmpty()) {
                    sendMessage(UiMessage(R.string.search_batch_bookmarked, listOf(result.succeeded.size), MessageType.SUCCESS))
                }
                if (result.failed.isNotEmpty()) {
                    sendMessage(UiMessage(R.string.search_batch_bookmark_failed, type = MessageType.ERROR))
                }
            } finally {
                _batchSaving.value = false
            }
        }
    }

    private fun loadHotTags() {
        viewModelScope.launch {
            val cached = runCatching { userPreferences.hotTags.first() }.getOrDefault(emptyList())
            val cachedAt = runCatching { userPreferences.hotTagsUpdatedAt.first() }.getOrDefault(0L)
            if (cached.isNotEmpty() && System.currentTimeMillis() - cachedAt < HOT_TAGS_TTL_MS) {
                _hotTags.value = cached.map { TrendingTag(tag = it) }
                return@launch
            }
            runCatching { pixivRepository.api.homeTags() }
                .onSuccess { tags ->
                    val names = tags
                        .map { it.translated_name ?: it.tag ?: "" }
                        .filter { it.isNotBlank() }
                    _hotTags.value = names.map { TrendingTag(tag = it) }
                    if (names.isNotEmpty()) {
                        viewModelScope.launch {
                            runCatching {
                                userPreferences.setHotTags(names)
                                userPreferences.setHotTagsUpdatedAt(System.currentTimeMillis())
                            }
                        }
                    }
                }
        }
    }
}
