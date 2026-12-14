package com.pixiv.reader.feature.discover.state

import androidx.lifecycle.viewModelScope
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.pixiv.api.Pageable
import com.pixiv.api.model.AutocompleteTag
import com.pixiv.api.model.Illust
import com.pixiv.api.model.IllustResponse
import com.pixiv.api.model.Novel
import com.pixiv.api.model.NovelResponse
import com.pixiv.api.model.SearchGenreOption
import com.pixiv.api.model.SearchLangOption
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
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

    val query = MutableStateFlow("")
    val type = MutableStateFlow(SearchType.ILLUST)
    val filters = MutableStateFlow(SearchFilters())

    // submitSearch 在此置 true 前挂起，防止异步恢复值覆盖显式设置的筛选或引发首屏错乱
    private val filtersRestored = MutableStateFlow(false)
    private var filtersManuallySet = false

    private val _hotTags = MutableStateFlow<List<TrendingTag>>(emptyList())
    val hotTags: StateFlow<List<TrendingTag>> = _hotTags.asStateFlow()

    private val _suggestions = MutableStateFlow<List<AutocompleteTag>>(emptyList())
    val suggestions: StateFlow<List<AutocompleteTag>> = _suggestions.asStateFlow()

    private val _hasSearched = MutableStateFlow(false)
    val hasSearched: StateFlow<Boolean> = _hasSearched.asStateFlow()

    // 与输入框草稿 query 隔离：切 Tab、重试、常用搜索快照均基于已提交关键词
    private val _submittedQuery = MutableStateFlow<String?>(null)
    private val _submittedSearch = MutableStateFlow<SavedSearch?>(null)
    internal val submittedSearch = _submittedSearch.asStateFlow()

    private val gson = Gson()
    private val savedSearchType = object : TypeToken<List<SavedSearch>>() {}.type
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
        viewModelScope.launch {
            query.collectLatest { q ->
                _suggestions.value = emptyList()
                if (q.isBlank() || PixivUrlParser.parse(q) != null) return@collectLatest

                delay(300)
                val result = runCatching { pixivRepository.api.searchAutocomplete(q) }
                // runCatching 会吞掉 CancellationException，需显式检查协程存活并校验词未过期
                currentCoroutineContext().ensureActive()
                if (query.value == q) {
                    _suggestions.value = result.getOrNull()?.tags.orEmpty().take(8)
                }
            }
        }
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
        val word = _submittedQuery.value
        _submittedSearch.value = if (word.isNullOrBlank()) {
            null
        } else {
            planFor(word, type.value).savedSnapshot
        }
    }

    fun onQueryChange(value: String) {
        query.value = value
        if (value.isBlank() && _hasSearched.value) {
            _hasSearched.value = false
            _submittedQuery.value = null
            _submittedSearch.value = null
            resetAllTabs()
        }
    }

    fun clearSearch() {
        query.value = ""
        _hasSearched.value = false
        _submittedQuery.value = null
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
        if (_hasSearched.value) {
            ensureTabLoaded(value)
        }
    }

    /** Pager 点按或滑动预载：仅启动目标 Tab 加载，不改正式选中类型与头部收藏快照。 */
    fun prefetchTab(value: SearchType) {
        if (_hasSearched.value) {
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
        val draft = query.value.trim()
        val activeWord = _submittedQuery.value
        when {
            draft.isNotBlank() && (activeWord == null || draft != activeWord) -> submitSearch(draft)
            activeWord != null -> {
                invalidateStaleTabs(activeWord)
                ensureTabLoaded(type.value)
            }
        }
    }

    /** 筛选芯片删除：基于原始 filters 做增量修改，避免裁剪快照误清其他 Tab 专属字段。 */
    internal fun updateFiltersAndRefresh(transform: (SearchFilters) -> SearchFilters) {
        applyFilters(transform(filters.value))
        val activeWord = _submittedQuery.value ?: return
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
        viewModelScope.launch {
            try {
                userPreferences.updateSavedSearches { raw ->
                    val remaining = decodeSavedSearches(raw).filterNot { it == search }
                    gson.toJson(if (saved) (listOf(search) + remaining).take(20) else remaining, savedSearchType)
                }
                if (!saved) {
                    sendMessage(
                        UiMessage(
                            res = R.string.search_saved_removed_msg,
                            args = listOf(search.keyword),
                            type = MessageType.INFO,
                            actionRes = CoreR.string.core_action_undo,
                            onAction = { setSearchSaved(search, true) },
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
        val activeWord = _submittedQuery.value ?: return
        invalidateStaleTabs(activeWord)
        ensureTabLoaded(type.value)
    }

    fun clearFiltersAndRetry() {
        applyFilters(SearchFilters())
        val activeWord = _submittedQuery.value ?: return
        invalidateStaleTabs(activeWord)
        ensureTabLoaded(type.value, force = true)
    }

    private fun decodeSavedSearches(raw: String?): List<SavedSearch> =
        runCatching { gson.fromJson<List<SavedSearch>>(raw, savedSearchType).orEmpty() }.getOrDefault(emptyList())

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
                    _genreOptions.value = resp.novel?.genre?.options.orEmpty()
                    _langOptions.value = resp.novel?.lang?.options.orEmpty()
                }
        }
    }

    fun search() = submitSearch(query.value)

    /** 原子提交一次搜索会话（深链/历史/联想/常用搜索共用），避免先切类型再换词引发双请求。 */
    internal fun submitSearch(
        keyword: String,
        targetType: SearchType? = null,
        explicitFilters: SearchFilters? = null,
    ) {
        val rawWord = keyword.trim()
        if (rawWord.isBlank()) return
        if (query.value != rawWord) query.value = rawWord
        if (targetType != null) type.value = targetType
        if (explicitFilters != null) {
            filtersManuallySet = true
            filters.value = explicitFilters
        }
        val activeType = type.value
        val previousWord = _submittedQuery.value
        _submittedQuery.value = rawWord
        _hasSearched.value = true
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
        val rawWord = _submittedQuery.value ?: return
        val slot = slotFor(targetType)
        if (!filtersRestored.value && !filtersManuallySet) {
            // 首次冷启动等待 DataStore 恢复筛选：先切 LOADING 占位骨架，恢复后再解析计划并发起请求
            if (slot.initialJob?.isActive == true) return
            slot.status.value = TabSearchStatus(plan = null, phase = TabLoadPhase.LOADING)
            slot.initialJob = viewModelScope.launch {
                filtersRestored.first { it }
                ensureActive()
                val currentWord = _submittedQuery.value ?: return@launch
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
        when (targetType) {
            SearchType.ILLUST -> launchSlot(
                slot = illustSlot,
                plan = plan,
                fetch = { fetchIllustPage(plan) },
                fetchNext = { url -> pixivRepository.api.getNextIllusts(url).filteredBy(plan.effectiveFilters) },
            )
            SearchType.NOVEL -> launchSlot(
                slot = novelSlot,
                plan = plan,
                fetch = { fetchNovelPage(plan) },
                fetchNext = { url -> pixivRepository.api.getNextNovels(url).filteredBy(plan.effectiveFilters) },
            )
            SearchType.USER -> launchSlot(
                slot = userSlot,
                plan = plan,
                fetch = { pixivRepository.api.searchUsers(plan.rawWord) },
                fetchNext = { url -> pixivRepository.api.getNextUsers(url) },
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

    private suspend fun fetchIllustPage(plan: SearchPlan): IllustResponse {
        val f = plan.effectiveFilters
        if (plan.mode == SearchMode.POPULAR_PREVIEW) {
            val resp = pixivRepository.api.popularPreview(
                word = plan.requestWord,
                searchTarget = plan.searchTarget,
                startDate = plan.startDate,
                endDate = plan.endDate,
                bookmarkNumMin = f.bookmarkNumMin,
                tool = f.tool,
                lang = f.lang,
                searchAiType = plan.searchAiType,
                ratioPattern = f.ratioPattern,
            )
            return resp.copy(
                illusts = resp.illusts.take(10)
                    .filter { matchesClientFilter(it.illust_ai_type, it.x_restrict, f) }
                    .distinctBy { it.id },
                next_url = null,
            )
        }
        val res = resolutionRange(f.resolutionBucket)
        val resp = pixivRepository.api.searchIllusts(
            word = plan.requestWord,
            sort = plan.effectiveSort,
            searchTarget = plan.searchTarget,
            startDate = plan.startDate,
            endDate = plan.endDate,
            bookmarkNumMin = f.bookmarkNumMin,
            tool = f.tool,
            lang = f.lang,
            searchAiType = plan.searchAiType,
            ratioPattern = f.ratioPattern,
            contentType = f.contentType,
            widthMin = res?.widthMin,
            widthMax = res?.widthMax,
            heightMin = res?.heightMin,
            heightMax = res?.heightMax,
        )
        return resp.filteredBy(f)
    }

    private suspend fun fetchNovelPage(plan: SearchPlan): NovelResponse {
        val f = plan.effectiveFilters
        if (plan.mode == SearchMode.POPULAR_PREVIEW) {
            val resp = pixivRepository.api.popularNovelPreview(
                word = plan.requestWord,
                searchTarget = plan.searchTarget,
                startDate = plan.startDate,
                endDate = plan.endDate,
            )
            return resp.copy(
                novels = resp.novels.take(10)
                    .filter { matchesClientFilter(it.novel_ai_type, it.x_restrict, f) }
                    .distinctBy { it.id },
                next_url = null,
            )
        }
        val body = bodyRange(f)
        val resp = pixivRepository.api.searchNovels(
            word = plan.requestWord,
            sort = plan.effectiveSort,
            searchTarget = plan.searchTarget,
            startDate = plan.startDate,
            endDate = plan.endDate,
            bookmarkNumMin = f.bookmarkNumMin,
            genre = f.genre,
            lang = f.lang,
            searchAiType = plan.searchAiType,
            isOriginalOnly = f.isOriginalOnly,
            isReplaceableOnly = f.isReplaceableOnly,
            textLengthMin = body.textMin,
            textLengthMax = body.textMax,
            wordCountMin = body.wordMin,
            wordCountMax = body.wordMax,
            readingTimeMin = body.readMin,
            readingTimeMax = body.readMax,
        )
        return resp.filteredBy(f)
    }

    private fun IllustResponse.filteredBy(f: SearchFilters): IllustResponse =
        if (!f.needsClientFilter()) this
        else copy(illusts = illusts.filter { matchesClientFilter(it.illust_ai_type, it.x_restrict, f) })

    private fun NovelResponse.filteredBy(f: SearchFilters): NovelResponse =
        if (!f.needsClientFilter()) this
        else copy(novels = novels.filter { matchesClientFilter(it.novel_ai_type, it.x_restrict, f) })

    fun loadMore(resultType: SearchType) {
        val slot = slotFor(resultType)
        val status = slot.status.value
        if (!_hasSearched.value || type.value != resultType) return
        if (status.phase != TabLoadPhase.READY || status.isPopularPreview) return
        if (slot.initialJob?.isActive == true || slot.moreJob?.isActive == true) return
        slot.moreJob = viewModelScope.launch {
            slot.paged.loadMore()
        }
    }

    fun retry(targetType: SearchType = type.value) {
        if (!_hasSearched.value) return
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
                        onAction = {
                            viewModelScope.launch { runCatching { searchHistoryDao.upsert(entity) } }
                        },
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
            val snapshot = runCatching { searchHistoryDao.getAll() }.getOrDefault(emptyList())
            if (snapshot.isEmpty()) return@launch
            runCatching { searchHistoryDao.clearAll() }.onSuccess {
                sendMessage(
                    UiMessage(
                        res = R.string.search_history_cleared_msg,
                        args = listOf(snapshot.size),
                        type = MessageType.INFO,
                        actionRes = CoreR.string.core_action_undo,
                        onAction = {
                            viewModelScope.launch { runCatching { searchHistoryDao.upsertAll(snapshot) } }
                        },
                    ),
                )
            }
        }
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

    fun batchBookmarkSelected(type: SearchType, selectedIds: Set<Long>) {
        if (selectedIds.isEmpty() || type == SearchType.USER) return
        viewModelScope.launch {
            var succeeded = 0
            for (id in selectedIds) {
                val result = when (type) {
                    SearchType.ILLUST -> favoriteActions.toggleIllustFavorite(id, nowFavorite = true)
                    SearchType.NOVEL -> favoriteActions.toggleNovelFavorite(id, nowFavorite = true)
                    SearchType.USER -> Result.failure(IllegalArgumentException())
                }
                if (result.isSuccess) succeeded++
            }
            if (succeeded > 0) {
                sendMessage(
                    UiMessage(
                        R.string.search_batch_bookmarked,
                        listOf(succeeded),
                        MessageType.SUCCESS,
                    ),
                )
            } else {
                sendMessage(UiMessage(R.string.search_batch_bookmark_failed, type = MessageType.ERROR))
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
            runCatching { pixivRepository.api.getTrendingTags("illust") }
                .onSuccess { resp ->
                    val names = resp.trend_tags.take(10)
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
