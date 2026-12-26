package com.pixiv.reader.feature.discover.ui

import com.pixiv.reader.shared.PageActions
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
import com.pixiv.reader.core.common.parse.PixivLink
import com.pixiv.reader.core.common.parse.parseNumericId
import com.pixiv.reader.core.ui.component.input.PageSelection
import com.pixiv.reader.feature.discover.state.*
import com.pixiv.reader.shared.SearchOptions
import com.pixiv.reader.shared.design.BackHandler
import com.pixiv.reader.shared.design.localizedString

@Composable
fun DiscoverPage(
    session: SearchSession,
    options: SearchOptions,
    parseLink: (String) -> PixivLink?,
    onSearch: (String) -> Unit,
    pages: PageActions,
    openWork: (Work) -> Unit = { pages.navigate(Destination.Detail(it)) },
    fieldModifier: Modifier = Modifier,
    onEdit: () -> Unit = {},
    onApply: (SearchFilters) -> Unit = { session.applyFilters(it, submitDraft = true) },
    idle: @Composable () -> Unit,
    results: @Composable ColumnScope.() -> Unit,
) {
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
            input.submitted != null -> results()
            word.isEmpty() -> idle()
            else -> {
                val link = remember(word) { parseLink(word) }
                SuggestionList(
                    suggestions, link, if (link == null) parseNumericId(word) else null,
                    onOpenLink = { onSearch(word) },
                    onOpenNovel = { openWork(detailPage(it, Kind.NOVEL).work) },
                    onOpenIllust = { openWork(detailPage(it, Kind.ILLUST).work) },
                    onOpenUser = { openWork(detailPage(it, Kind.USER).work) },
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
fun ColumnScope.SearchResultsPager(
    session: SearchSession,
    options: SearchOptions,
    isSaved: Boolean,
    onSave: (SavedSearch, Boolean) -> Unit,
    hasVisible: Boolean,
    closeDetail: () -> Unit,
    canSelect: Boolean = true,
    selectionBar: @Composable (SearchType, PageSelection<Long>) -> Unit,
    content: @Composable (SearchType, Boolean, PageSelection<Long>?) -> Unit,
) {
    val type by session.type.collectAsState()
    val submitted by session.submittedSearch.collectAsState()
    val selection by session.selection.collectAsState()
    val pager = rememberPagerState(initialPage = type.ordinal) { SearchType.entries.size }
    val current = SearchType.entries[pager.currentPage]
    val status by session.status(current).collectAsState()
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
                selectionMode = choosing, hasVisible = hasVisible && current == type,
                onSelect = { closeDetail(); session.startSelection() },
                isSavedSearch = isSaved, canSave = submitted != null,
                onSave = { submitted?.let { onSave(it, !isSaved) } },
            )
        },
        selectionBar = { selection?.let { selectionBar(type, it) } },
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
        content(page, visible, selection.takeIf { choosing && visible && page == type })
    }
}
