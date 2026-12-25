package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.interaction.BatchOperation
import com.pixiv.reader.core.interaction.SelectionBatch
import com.pixiv.reader.core.interaction.UndoHistory
import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.reader.shared.SearchGenreOption
import com.pixiv.reader.shared.SearchLangOption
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
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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

    private class TabSlot<T>(val paged: PagedState<T>) {
        val status = MutableStateFlow(TabSearchStatus())
        var initialJob: Job? = null
        var moreJob: Job? = null

        fun reset() {
            initialJob?.cancel()
            initialJob = null
            moreJob?.cancel()
            moreJob = null
            paged.reset()
            status.value = TabSearchStatus()
        }
    }

    private val _batchSaving = MutableStateFlow(false)
    val batchSaving = _batchSaving.asStateFlow()
    internal val launchSearch = SearchDelivery()
    private val _input = MutableStateFlow(SearchInput())
    val input = _input.asStateFlow()
    val type = MutableStateFlow(SearchType.ILLUST)
    val filters = MutableStateFlow(SearchFilters())

    // submitSearch 在此置 true 前挂起，防止异步恢复值覆盖显式设置的筛选或引发首屏错乱
    private val filtersRestored = MutableStateFlow(false)
    private var filtersManuallySet = false

    private val _hotTags = MutableStateFlow<List<TrendingTag>>(emptyList())
    val hotTags: StateFlow<List<TrendingTag>> = _hotTags.asStateFlow()

    private var suggestionJob: Job? = null
    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions = _suggestions.asStateFlow()
    private val _submittedSearch = MutableStateFlow<SavedSearch?>(null)
    internal val submittedSearch = _submittedSearch.asStateFlow()

    private val gson = Gson()
    private val savedSearchType = object : TypeToken<List<SavedSearch>>() {}.type
    private val savedUndo = UndoHistory<SavedSearch>(favoriteActions::interactionVersion)
    internal val savedSearches = userPreferences.savedSearches
        .map(::decodeSavedSearches)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val searchHistory: StateFlow<List<SearchHistoryEntity>> =
        searchHistoryDao.observeRecent(20)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _toolOptions = MutableStateFlow<List<String>>(emptyList())
    val toolOptions: StateFlow<List<String>> = _toolOptions.asStateFlow()

    private val _genreOptions = MutableStateFlow<List<SearchGenreOption>>(emptyList())
    val genreOptions: StateFlow<List<SearchGenreOption>> = _genreOptions.asStateFlow()

    private val _langOptions = MutableStateFlow<List<SearchLangOption>>(emptyList())
    val langOptions: StateFlow<List<SearchLangOption>> = _langOptions.asStateFlow()

    val isPremium: StateFlow<Boolean> = MutableStateFlow(pixivRepository.pixivApi.session.isPremium)

    // 跨页重复 ID 会导致列表 key 冲突；用户预览缺失 user 时返回 null 避免误去重
    val illustPaged = PagedState<Illust>(keySelector = { it.id })
    val novelPaged = PagedState<Novel>(keySelector = { it.id })
    val userPaged = PagedState<UserPreview>(keySelector = { it.user?.id })

    private val illustSlot = TabSlot(illustPaged)
    private val novelSlot = TabSlot(novelPaged)
    private val userSlot = TabSlot(userPaged)

    internal val illustStatus: StateFlow<TabSearchStatus> = illustSlot.status.asStateFlow()
    internal val novelStatus: StateFlow<TabSearchStatus> = novelSlot.status.asStateFlow()
    internal val userStatus: StateFlow<TabSearchStatus> = userSlot.status.asStateFlow()

    init {
        loadHotTags()
        loadOptions()
        loadSavedFilters()
    }

    private fun slotFor(searchType: SearchType): TabSlot<*> = when (searchType) {
        SearchType.ILLUST -> illustSlot
        SearchType.NOVEL -> novelSlot
        SearchType.USER -> userSlot
    }

    private fun allSlots(): List<Pair<SearchType, TabSlot<*>>> = listOf(
        SearchType.ILLUST to illustSlot,
        SearchType.NOVEL to novelSlot,
        SearchType.USER to userSlot,
    )

    private fun planFor(
        rawWord: String,
        searchType: SearchType,
        currentFilters: SearchFilters = filters.value,
        today: LocalDate = LocalDate.now(),
    ): SearchPlan = resolveSearchPlan(
        rawWord = rawWord,
        type = searchType,
        filters = currentFilters,
        isPremium = isPremium.value,
        today = today,
    )

    private fun syncSubmittedSearch() {
        val word = input.value.submitted
        _submittedSearch.value = if (word.isNullOrBlank()) {
            null
        } else {
            planFor(word, type.value).savedSnapshot
        }
    }

    fun onQueryChange(value: String) {
        val edited = input.value.edit(value)
        if (edited == input.value) return
        if (edited.draft.isEmpty()) return clearSearch()
        _input.value = edited
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        if (edited.submitted == null) suggestionJob = viewModelScope.launch {
            _suggestions.value = edited.suggestions(PixivUrlParser.parse(value) != null) {
                pixivRepository.api.suggestTagNames(it)
            }
        }
    }

    fun clearSearch() {
        suggestionJob?.cancel()
        _input.value = SearchInput()
        _submittedSearch.value = null
        _suggestions.value = emptyList()
        resetAllTabs()
    }

    private fun resetAllTabs() {
        allSlots().forEach { (_, slot) -> slot.reset() }
    }

    /** 仅作废有效搜索计划已变化的 Tab，未受影响的 Tab 保留缓存与滚动位置。 */
    private fun invalidateStaleTabs(rawWord: String, today: LocalDate = LocalDate.now()) {
        for ((tabType, slot) in allSlots()) {
            val expected = planFor(rawWord, tabType, today = today)
            val current = slot.status.value
            if (current.plan != null && current.plan != expected) {
                slot.reset()
            }
        }
    }

    /**
     * 正式切换选中 Tab：不修改原始 filters，不清空其他 Tab 缓存，不重复写入搜索历史；
     * 若目标 Tab 已以相同有效查询键加载（或在途），直接复用。
     */
    fun setType(value: SearchType) {
        if (type.value != value) {
            type.value = value
            syncSubmittedSearch()
        }
        if (input.value.submitted != null) {
            ensureTabLoaded(value)
        }
    }

    /** Pager 点按或滑动预载：仅启动目标 Tab 加载，不改正式选中类型与头部收藏快照。 */
    fun prefetchTab(value: SearchType) {
        if (input.value.submitted != null) {
            ensureTabLoaded(value)
        }
    }

    fun applyFilters(value: SearchFilters) {
        filtersManuallySet = true
        filters.value = value
        syncSubmittedSearch()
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

    /** 筛选面板确认：仅作废受影响的 Tab；若输入框改了新词或尚未搜过则正式提交。 */
    fun applyFiltersAndSearch(value: SearchFilters) {
        applyFilters(value)
        val activeWord = input.value.submitted
        when {
            input.value.changed -> submitSearch(input.value.draft)
            activeWord != null -> {
                invalidateStaleTabs(activeWord)
                ensureTabLoaded(type.value)
            }
        }
    }

    /** 筛选芯片删除：基于原始 filters 做增量修改，避免裁剪快照误清其他 Tab 专属字段。 */
    internal fun updateFiltersAndRefresh(transform: (SearchFilters) -> SearchFilters) {
        applyFilters(transform(filters.value))
        val activeWord = input.value.submitted ?: return
        invalidateStaleTabs(activeWord)
        ensureTabLoaded(type.value)
    }

    internal fun openSavedSearch(saved: SavedSearch) {
        submitSearch(
            keyword = saved.keyword,
            targetType = saved.type,
            explicitFilters = saved.filters,
        )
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

    fun switchToLatestSort() {
        // 使用 withSort 确保 title_and_caption 同步回退，避免又被降级回热门预览
        applyFilters(filters.value.withSort("date_desc"))
        val activeWord = input.value.submitted ?: return
        invalidateStaleTabs(activeWord)
        ensureTabLoaded(type.value)
    }

    fun clearFiltersAndRetry() {
        applyFilters(SearchFilters())
        val activeWord = input.value.submitted ?: return
        invalidateStaleTabs(activeWord)
        ensureTabLoaded(type.value, force = true)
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
            if (!filtersManuallySet) {
                filters.value = SearchFilters(
                    sort = sort,
                    searchTarget = target.takeIf { it in ALL_SEARCH_TARGETS } ?: "partial_match_for_tags",
                    bookmarkNumMin = bookmarkMin.takeIf { it > 0 },
                    keywordUsersBucket = keywordUsers.takeIf { it > 0 },
                    aiType = aiType,
                )
                syncSubmittedSearch()
            }
            filtersRestored.value = true
        }
    }

    private fun loadOptions() {
        viewModelScope.launch {
            runCatching { pixivRepository.api.searchOptions(word = "") }
                .onSuccess { resp ->
                    _toolOptions.value = resp.illust?.tool?.options.orEmpty()
                    _genreOptions.value = resp.novel?.genre?.options.orEmpty().map { SearchGenreOption(it.id, it.label) }
                    _langOptions.value = resp.novel?.lang?.options.orEmpty().map { SearchLangOption(it.code, it.name) }
                }
        }
    }

    fun search() = submitSearch(input.value.draft)

    /** 原子提交一次搜索会话（深链/历史/联想/常用搜索共用），避免先切类型再换词引发双请求。 */
    internal fun submitSearch(
        keyword: String,
        targetType: SearchType? = null,
        explicitFilters: SearchFilters? = null,
    ) {
        if (keyword.isBlank()) return
        val previousWord = input.value.submitted
        val next = input.value.submit(keyword)
        val rawWord = requireNotNull(next.submitted)
        suggestionJob?.cancel()
        _suggestions.value = emptyList()
        _input.value = next
        if (targetType != null) type.value = targetType
        if (explicitFilters != null) {
            filtersManuallySet = true
            filters.value = explicitFilters
        }
        val activeType = type.value
        syncSubmittedSearch()
        recordHistory(rawWord)

        if (previousWord != rawWord) {
            resetAllTabs()
        } else {
            invalidateStaleTabs(rawWord)
        }
        ensureTabLoaded(activeType, force = previousWord == rawWord && explicitFilters == null)
    }

    private fun ensureTabLoaded(targetType: SearchType, force: Boolean = false) {
        val rawWord = input.value.submitted ?: return
        val slot = slotFor(targetType)
        if (!filtersRestored.value && !filtersManuallySet) {
            // 首次冷启动等待 DataStore 恢复筛选：先切 LOADING 占位骨架，恢复后再解析计划并发起请求
            if (slot.initialJob?.isActive == true) return
            slot.status.value = TabSearchStatus(plan = null, phase = TabLoadPhase.LOADING)
            slot.initialJob = viewModelScope.launch {
                filtersRestored.first { it }
                ensureActive()
                val currentWord = input.value.submitted ?: return@launch
                syncSubmittedSearch()
                val plan = planFor(currentWord, targetType)
                launchTabRequest(targetType, plan)
            }
            return
        }

        val plan = planFor(rawWord, targetType)
        val current = slot.status.value
        if (!force && current.plan == plan) {
            when (current.phase) {
                TabLoadPhase.READY,
                TabLoadPhase.LOADING,
                TabLoadPhase.ERROR,
                -> return
                TabLoadPhase.IDLE -> Unit
            }
        }
        launchTabRequest(targetType, plan)
    }

    private fun launchTabRequest(targetType: SearchType, plan: SearchPlan) {
        val request = plan.toRequest()
        when (targetType) {
            SearchType.ILLUST -> launchSlot(
                slot = illustSlot,
                plan = plan,
                fetch = { pixivRepository.api.fetchIllustPage(request) },
                fetchNext = { url -> pixivRepository.api.fetchIllustPage(request, url) },
            )
            SearchType.NOVEL -> launchSlot(
                slot = novelSlot,
                plan = plan,
                fetch = { pixivRepository.api.fetchNovelPage(request) },
                fetchNext = { url -> pixivRepository.api.fetchNovelPage(request, url) },
            )
            SearchType.USER -> launchSlot(
                slot = userSlot,
                plan = plan,
                fetch = { pixivRepository.api.fetchUserPage(plan.rawWord) },
                fetchNext = { url -> pixivRepository.api.fetchUserPage(plan.rawWord, url) },
            )
        }
    }

    private fun <T> launchSlot(
        slot: TabSlot<T>,
        plan: SearchPlan,
        fetch: suspend () -> Pageable<T>,
        fetchNext: suspend (String) -> Pageable<T>,
    ) {
        slot.initialJob?.cancel()
        slot.moreJob?.cancel()
        slot.moreJob = null
        slot.paged.reset()
        slot.status.value = TabSearchStatus(plan = plan, phase = TabLoadPhase.LOADING)
        slot.initialJob = viewModelScope.launch {
            slot.paged.loadInitial(
                fetch = { runWithNonEmptyError(fetch) },
                fetchNext = fetchNext,
            )
            currentCoroutineContext().ensureActive()
            if (plan.mode == SearchMode.PAGED) {
                slot.paged.loadMoreWhenSearchIsEmpty()
                currentCoroutineContext().ensureActive()
            }
            val failed = slot.paged.error.value != null && slot.paged.items.value.isEmpty()
            slot.status.value = TabSearchStatus(
                plan = plan,
                phase = if (failed) TabLoadPhase.ERROR else TabLoadPhase.READY,
            )
        }
    }

    private suspend fun <T> runWithNonEmptyError(block: suspend () -> T): T = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        if (e.message.isNullOrBlank()) {
            throw IllegalStateException("load_failed", e)
        }
        throw e
    }

    fun loadMore(resultType: SearchType) {
        val slot = slotFor(resultType)
        val status = slot.status.value
        if (input.value.submitted == null || type.value != resultType) return
        if (status.phase != TabLoadPhase.READY || status.isPopularPreview) return
        if (slot.initialJob?.isActive == true || slot.moreJob?.isActive == true) return
        slot.moreJob = viewModelScope.launch {
            slot.paged.loadMore()
        }
    }

    fun retry(targetType: SearchType = type.value) {
        if (input.value.submitted == null) return
        ensureTabLoaded(targetType, force = true)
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
