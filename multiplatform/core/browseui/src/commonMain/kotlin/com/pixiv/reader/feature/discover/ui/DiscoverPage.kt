package com.pixiv.reader.feature.discover.ui

import com.pixiv.reader.feature.bookmark.SearchBatchBar
import com.pixiv.reader.core.common.model.TrendingTags
import com.pixiv.reader.shared.Trend
import com.pixiv.reader.core.interaction.WorkBatch
import com.pixiv.reader.core.interaction.BatchResult
import com.pixiv.reader.core.ui.component.actions.WorkCards
import com.pixiv.reader.shared.WorkEntry
import androidx.compose.runtime.key
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.core.ui.component.list.ResultCard
import com.pixiv.reader.core.ui.component.list.asPage
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.shared.detailPage
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.parse.parseNumericId
import com.pixiv.reader.core.ui.component.input.PageSelection
import com.pixiv.reader.feature.discover.state.*
import com.pixiv.reader.shared.SearchOptions
import com.pixiv.reader.shared.design.BackHandler
import com.pixiv.reader.shared.design.localizedString

@Composable
fun <T : WorkEntry> DiscoverPage(
    session: SearchSession<T>,
    cards: WorkCards<T, *>,
    openWork: (Work) -> Unit,
    onSearch: (String) -> Unit = { session.submitInput(cards.pages, it) },
    suggestion: (Work) -> Unit = openWork,
    tag: ((String) -> Unit)? = null,
    fieldModifier: Modifier = Modifier,
    onEdit: () -> Unit = {},
    onApply: (SearchFilters) -> Unit = { session.applyFilters(it, submitDraft = true) },
    records: SearchRecords,
    trends: TrendingTags<Trend>,
    onIdleSearch: (String) -> Unit = { session.submit(it) },
    onOpenSaved: (SavedSearch) -> Unit = { session.submit(it.keyword, it.type, it.filters) },
    closeDetail: () -> Unit,
    selectedId: Long? = null,
    contentFilter: ContentFilterConfig? = null,
    canSelect: Boolean = true,
    errorLabel: String? = null,
    grid: (SearchPlan) -> LazyStaggeredGridState? = { null },
    list: (SearchPlan) -> LazyListState? = { null },
    batch: WorkBatch? = null,
    report: suspend (BatchResult<Long>) -> Unit,
    shown: (Work) -> Work = { it },
    editTags: Boolean = false,
    enqueueImages: ((Set<Long>) -> Unit)? = null,
    download: (suspend (Work) -> Unit)? = null,
    downloadHint: String? = null,
) {
    val pages = cards.pages
    val options by session.options.collectAsState()
    val saved by records.saved.collectAsState()
    val input by session.input.collectAsState()
    val type by session.type.collectAsState()
    val filters by session.filters.collectAsState()
    val suggestions by session.suggestions.collectAsState()
    var showFilter by remember { mutableStateOf(false) }
    val word = input.draft.trim()
    Column(Modifier.fillMaxSize()) {
        SearchField(
            query = input.draft,
            onQueryChange = { onEdit(); session.edit(it) },
            onSearch = { onSearch(word) },
            onClear = { onEdit(); session.clear() },
            onOpenFilter = { showFilter = true },
            onOpenReverseSearch = { pages.navigate(Destination.ReverseSearch) },
            showFilter = type != SearchType.USER,
            activeFilterCount = activeSearchFilters(type, filters, options.genres, options.languages).size,
            fieldModifier = fieldModifier,
        )
        when {
            input.submitted != null -> SearchResultsPager(
                session, options, saved, records::setSaved, closeDetail, selectedId,
                contentFilter, canSelect, errorLabel, grid, list,
                selectionBar = { page, selection, visible, items ->
                    cards.SearchBatchBar(
                        session, page, selection, visible, items, batch, report,
                        shown, editTags, enqueueImages, download, downloadHint,
                    )
                },
            ) { row, items, modifier, checked, toggle ->
                cards.Card(row, modifier, { items }, checked, toggle, tag = tag, open = openWork)
            }
            word.isEmpty() -> DiscoverIdleLayout(
                trends.tags.collectAsState().value, records, records.recent.collectAsState().value, saved,
                options, onIdleSearch, onOpenSaved, pages,
            )
            else -> {
                val link = remember(session, word) { session.parseLink(word) }
                SuggestionList(
                    suggestions, link, if (link == null) parseNumericId(word) else null,
                    onOpenLink = { onSearch(word) },
                    onOpenNovel = { suggestion(detailPage(it, Kind.NOVEL).work) },
                    onOpenIllust = { suggestion(detailPage(it, Kind.ILLUST).work) },
                    onOpenUser = { suggestion(detailPage(it, Kind.USER).work) },
                    onOpenSeries = pages::openSeries, onPick = onSearch,
                )
            }
        }
    }
    if (showFilter) FilterBottomSheet(
        filters = filters, type = type, hasQuery = word.isNotEmpty() || input.submitted != null,
        toolOptions = options.tools, genreOptions = options.genres, langOptions = options.languages,
        isPremium = session.premium, onDismiss = { showFilter = false },
        onApply = { onApply(it); showFilter = false },
    )
}

@Composable
fun SavedSearch.labels(options: SearchOptions) = listOf(localizedString(type.labelRes)) +
    activeSearchFilters(type, filters, options.genres, options.languages).map { it.first }

@Composable
private fun <T> SearchSession<T>.snapshot(type: SearchType): PageSnapshot<T> = key(this, type) {
    val source by results(type).collectAsState()
    val controller = source?.controller
    if (controller == null) PageSnapshot() else key(controller) { controller.state.collectAsState().value }
}

@Composable
private fun <T : WorkEntry> ColumnScope.SearchResultsPager(
    session: SearchSession<T>,
    options: SearchOptions,
    saved: List<SavedSearch>,
    onSave: (SavedSearch, Boolean) -> Unit,
    closeDetail: () -> Unit,
    selectedId: Long?,
    contentFilter: ContentFilterConfig?,
    canSelect: Boolean,
    errorLabel: String?,
    grid: (SearchPlan) -> LazyStaggeredGridState?,
    list: (SearchPlan) -> LazyListState?,
    selectionBar: @Composable (SearchType, PageSelection<Long>, Set<Long>, List<T>) -> Unit,
    card: ResultCard<T>,
) {
    val type by session.type.collectAsState()
    val submitted by session.submittedSearch.collectAsState()
    val selection by session.selection.collectAsState()
    val pager = rememberPagerState(initialPage = type.ordinal) { SearchType.entries.size }
    val current = SearchType.entries[pager.currentPage]
    val status by session.status(current).collectAsState()
    val isSaved = submitted in saved
    val active = session.snapshot(type)
    val accepts: ((T) -> Boolean)? = remember(contentFilter) {
        if (contentFilter?.isActive != true) null else ({ row: T ->
            val item = row.work
            contentFilter.acceptsWork(item.adult, item.ai)
        })
    }
    val visibleIds = remember(active.items, type, accepts) {
        if (type == SearchType.USER) emptySet() else active.items.asSequence()
            .filter { accepts?.invoke(it) != false }.map { it.work.id }.toSet()
    }
    LaunchedEffect(selectedId, visibleIds) {
        if (selectedId != null && selectedId !in visibleIds) closeDetail()
    }
    val choosing = selection != null && canSelect && current == type && type != SearchType.USER
    BackHandler(choosing, session::exitSelection)
    LaunchedEffect(session, type) {
        if (pager.currentPage != type.ordinal) pager.scrollToPage(type.ordinal)
    }
    // 目标页可以预载，只有滑动落位才改变已提交类型，取消手势不切换收藏或详情的归属。
    LaunchedEffect(session, pager.targetPage) { session.prefetch(SearchType.entries[pager.targetPage]) }
    LaunchedEffect(session, pager.settledPage) { session.select(SearchType.entries[pager.settledPage]) }
    SearchResultPages(
        state = pager,
        selecting = choosing,
        showPopularPreview = status.isPopularPreview && !session.premium && current != SearchType.USER,
        onSwitchToLatest = { session.applyFilters(session.filters.value.withSort("date_desc")) },
        header = { select ->
            SearchResultHeader(
                currentTab = current, onTab = { session.prefetch(it); select(it) },
                supportsSelection = canSelect && current != SearchType.USER,
                selectionMode = choosing, hasVisible = visibleIds.isNotEmpty() && current == type,
                onSelect = { closeDetail(); session.startSelection() },
                isSavedSearch = isSaved, canSave = submitted != null,
                onSave = { submitted?.let { onSave(it, !isSaved) } },
            )
        },
        selectionBar = { selection?.let { selectionBar(type, it, visibleIds, active.items) } },
        filters = {
            submitted?.let { query ->
                ActiveFilterChips(
                    activeSearchFilters(query.type, query.filters, options.genres, options.languages),
                    onRemove = { session.applyFilters(it(session.filters.value)) },
                    onClear = { session.applyFilters(SearchFilters(), force = true) },
                )
            }
        },
    ) { page, visible ->
        val plan = session.plan(page)
        val data = if (page == type) active else session.snapshot(page)
        val gridState = plan?.let(grid)
        SearchResultList(
            session, page, data.asPage(visible, errorLabel), { it.work.id },
            selection.takeIf { choosing && visible && page == type },
            itemFilter = accepts.takeUnless { page == SearchType.USER },
            grid = gridState, list = plan?.let(list), pinch = gridState != null, itemContent = card,
        )
    }
}
