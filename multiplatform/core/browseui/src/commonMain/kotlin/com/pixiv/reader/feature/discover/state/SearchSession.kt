package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.shared.WorkEntry
import com.pixiv.reader.shared.accepts
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.destination
import com.pixiv.reader.shared.searchTypeOrNull
import com.pixiv.reader.shared.BrowseCatalog
import com.pixiv.reader.shared.SearchOptions
import com.pixiv.reader.shared.window
import com.pixiv.reader.core.common.model.optional
import com.pixiv.reader.core.common.model.MAX_FILTERED_PAGE_FILLS
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.ui.component.input.PageSelection
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

class SearchPage<T>(
    val controller: PageController<T>,
    val load: suspend () -> Unit,
)

suspend fun <T> PageController<T>.loadMoreWhenSearchIsEmpty() {
    repeat(MAX_FILTERED_PAGE_FILLS) {
        currentCoroutineContext().ensureActive()
        if (items.value.isNotEmpty() || !hasMore.value || error.value != null) return
        more()
    }
}

// 过滤条件变化时保留输入、已提交类型和筛选值，旧窗口的分页和联想请求不再回填。
fun <T : WorkEntry> BrowseCatalog<T>.searchSession(
    launch: (suspend () -> Unit) -> Job,
    premium: Boolean,
    dateRange: (String?) -> Pair<String?, String?>?,
    parseLink: (String) -> PixivLink?,
    resolve: (String) -> Destination? = { parseLink(it)?.destination() },
    initial: Query? = null,
    previous: SearchSession<T>? = null,
    rules: FeedFilter? = null,
    keyOf: (T) -> Any = { it.work.id },
    record: (String) -> Unit = {},
    persist: (SearchFilters) -> Unit = {},
): SearchSession<T> {
    val draft = previous?.input?.value ?: SearchInput().submit(initial?.text.orEmpty())
    val type = previous?.type?.value ?: initial?.feed?.searchTypeOrNull() ?: SearchType.ILLUST
    val filters = previous?.filters?.value ?: initial?.let { it.filters ?: SearchFilters() }
    previous?.clear()
    return SearchSession(
        launch, premium, dateRange, parseLink = parseLink, resolve = resolve,
        initialType = type, initialInput = draft, initialFilters = filters,
        loadOptions = ::searchOptions, suggest = ::suggestions, record = record, persist = persist,
        source = { plan ->
            val query = plan.resultsQuery()
            val accepts = rules?.let { filter -> { row: T -> filter.accepts(query, row.work) } }
            val page = PageController(accepts = accepts, keyOf = keyOf)
            suspend fun load(cursor: String?) = fetch(query, cursor).window()
            SearchPage(page) {
                page.first({ load(null) }, ::load)
                // 本地过滤时 PageWindow 已按可见项补拉。仅服务端过滤时沿用最后成功的游标。
                if (accepts == null && plan.mode == SearchMode.PAGED) page.loadMoreWhenSearchIsEmpty()
            }
        },
    )
}

class SearchSession<T>(
    private val launch: (suspend () -> Unit) -> Job,
    val premium: Boolean,
    private val dateRange: (String?) -> Pair<String?, String?>?,
    private val source: (SearchPlan) -> SearchPage<T>,
    val parseLink: (String) -> PixivLink?,
    private val resolve: (String) -> Destination? = { parseLink(it)?.destination() },
    private val suggest: suspend (String) -> List<String>,
    private val record: (String) -> Unit = {},
    private val persist: (SearchFilters) -> Unit = {},
    initialType: SearchType = SearchType.ILLUST,
    initialFilters: SearchFilters? = null,
    initialInput: SearchInput = SearchInput(),
    loadOptions: (suspend () -> SearchOptions)? = null,
) {
    private class Tab<T> {
        val status = MutableStateFlow(TabSearchStatus())
        val updates = status.asStateFlow()
        val page = MutableStateFlow<SearchPage<T>?>(null)
        val results = page.asStateFlow()
        var first: Job? = null
        var more: Job? = null

        fun reset() {
            first?.cancel()
            more?.cancel()
            first = null
            more = null
            page.value?.controller?.reset()
            page.value = null
            status.value = TabSearchStatus()
        }
    }

    private val tabs = SearchType.entries.associateWith { Tab<T>() }
    private val draft = MutableStateFlow(initialInput)
    private val active = MutableStateFlow(initialType)
    private val criteria = MutableStateFlow(initialFilters ?: SearchFilters())
    private val matches = MutableStateFlow(emptyList<String>())
    private val choosing = MutableStateFlow<PageSelection<Long>?>(null)
    private var ready = initialFilters != null
    private var suggestion: Job? = null
    val delivery = SearchDelivery()
    val input = draft.asStateFlow()
    val type = active.asStateFlow()
    val filters = criteria.asStateFlow()
    val suggestions = matches.asStateFlow()
    val selection = choosing.asStateFlow()
    private val submitted = MutableStateFlow(plan(initialType)?.savedSnapshot)
    val submittedSearch = submitted.asStateFlow()

    private val choices = MutableStateFlow(SearchOptions())
    val options = choices.asStateFlow()

    init {
        if (loadOptions != null) launch { optional { loadOptions() }?.let { choices.value = it } }
    }

    fun results(type: SearchType) = tabs.getValue(type).results
    fun items(type: SearchType) = tabs.getValue(type).page.value?.controller?.items?.value.orEmpty()
    fun status(type: SearchType) = tabs.getValue(type).updates

    fun plan(type: SearchType): SearchPlan? = draft.value.submitted?.let {
        buildSearchPlan(it, type, criteria.value, premium, dateRange)
    }

    fun restore(filters: SearchFilters) {
        if (ready) return
        ready = true
        criteria.value = filters
        sync()
        for ((type, tab) in tabs) {
            if (tab.status.value.phase == TabLoadPhase.LOADING && tab.page.value == null) prefetch(type)
        }
    }

    private fun cancelSuggestions() {
        suggestion?.cancel()
        matches.value = emptyList()
    }

    fun edit(value: String) {
        val next = draft.value.edit(value)
        if (next == draft.value) return
        if (next.draft.isEmpty()) return clear()
        draft.value = next
        cancelSuggestions()
        if (next.submitted == null) suggestion = launch {
            val tags = next.suggestions(parseLink(value) != null, suggest)
            currentCoroutineContext().ensureActive()
            if (draft.value == next) matches.value = tags
        }
    }

    fun clear() {
        cancelSuggestions()
        draft.value = SearchInput()
        submitted.value = null
        exitSelection()
        tabs.values.forEach { it.reset() }
    }

    fun submitInput(
        pages: PageActions,
        input: String,
        target: SearchType? = null,
        filters: SearchFilters? = null,
        beforeSearch: () -> Unit = {},
    ) {
        val word = input.trim()
        val link = resolve(word)
        val term = when {
            link == null -> word
            link is Destination.Listing && link.query.feed == Feed.SEARCH -> link.query.text
            else -> return pages.navigate(link)
        }
        if (term.isBlank()) return
        beforeSearch()
        submit(term, target, filters)
    }

    fun submit(word: String, target: SearchType? = null, filters: SearchFilters? = null) {
        if (word.isBlank()) return
        val previous = draft.value.submitted
        cancelSuggestions()
        draft.value = draft.value.submit(word)
        val term = requireNotNull(draft.value.submitted)
        if (target != null) active.value = target
        if (filters != null) {
            ready = true
            criteria.value = filters
        }
        if (term != previous) tabs.values.forEach { it.reset() }
        record(term)
        sync()
        prefetch(active.value, force = term == previous && filters == null)
    }

    fun applyFilters(value: SearchFilters, submitDraft: Boolean = false, force: Boolean = false) {
        ready = true
        criteria.value = value
        persist(value)
        if (submitDraft && draft.value.changed) return submit(draft.value.draft)
        sync()
        prefetch(active.value, force)
    }

    private fun sync() {
        val next = plan(active.value)?.savedSnapshot
        if (next != submitted.value) exitSelection()
        submitted.value = next
        for ((type, tab) in tabs) {
            val old = tab.status.value.plan
            if (old != null && old != plan(type)) tab.reset()
        }
    }

    fun select(type: SearchType) {
        if (type != active.value) {
            active.value = type
            sync()
        }
        prefetch(type)
    }

    fun prefetch(type: SearchType, force: Boolean = false) {
        val plan = plan(type) ?: return
        val tab = tabs.getValue(type)
        if (!ready) {
            tab.status.value = TabSearchStatus(phase = TabLoadPhase.LOADING)
            return
        }
        val current = tab.status.value
        if (!force && current.plan == plan && current.phase != TabLoadPhase.IDLE) return
        if (type == active.value) exitSelection()
        tab.reset()
        val target = source(plan)
        tab.page.value = target
        tab.status.value = TabSearchStatus(plan, TabLoadPhase.LOADING)
        tab.first = launch {
            target.load()
            currentCoroutineContext().ensureActive()
            if (tab.page.value === target) {
                val page = target.controller.state.value
                val failed = page.failure != null && page.items.isEmpty()
                tab.status.value = TabSearchStatus(plan, if (failed) TabLoadPhase.ERROR else TabLoadPhase.READY)
            }
        }
    }

    fun more(type: SearchType) {
        val tab = tabs.getValue(type)
        val status = tab.status.value
        if (active.value != type || status.phase != TabLoadPhase.READY || status.isPopularPreview) return
        if (tab.first?.isActive == true || tab.more?.isActive == true) return
        val page = tab.page.value ?: return
        tab.more = launch { page.controller.more() }
    }

    fun startSelection() {
        if (active.value != SearchType.USER) choosing.value = PageSelection()
    }

    fun exitSelection() {
        choosing.value = null
    }
}
