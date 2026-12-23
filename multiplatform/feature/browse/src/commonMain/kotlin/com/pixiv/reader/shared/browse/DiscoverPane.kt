package com.pixiv.reader.shared.browse

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.feature.discover.state.*
import com.pixiv.reader.feature.discover.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

private val SearchType.feed get() = when (this) {
    SearchType.ILLUST -> Feed.SEARCH
    SearchType.NOVEL -> Feed.SEARCH_NOVELS
    SearchType.USER -> Feed.SEARCH_USERS
}

private val Feed.searchType get() = when (this) {
    Feed.SEARCH_NOVELS -> SearchType.NOVEL
    Feed.SEARCH_USERS -> SearchType.USER
    else -> SearchType.ILLUST
}

private fun AppUi.plan(query: Query, type: SearchType = query.feed.searchType) = buildSearchPlan(
    query.text, type, query.filters ?: SearchFilters(), catalog.premium, actions::dateRange,
)

private suspend fun <T> optional(fallback: T, load: suspend () -> T) = try {
    load()
} catch (cancel: CancellationException) {
    throw cancel
} catch (_: Exception) {
    fallback
}

@Composable
internal fun ColumnScope.DiscoverPane(state: BrowseState, open: (Work) -> Unit) {
    val app = LocalApp.current
    val focus = remember { FocusRequester() }
    val q = state.query
    val type = q.feed.searchType
    val filters = q.filters ?: SearchFilters()
    val text = state.text.trim()
    var options by remember(app.catalog) { mutableStateOf(SearchOptions()) }
    var saved by remember(app.library) { mutableStateOf(emptyList<Query>()) }
    var history by remember(app.library) { mutableStateOf(emptyList<String>()) }
    var showFilter by remember { mutableStateOf(false) }
    val chips = activeSearchFilters(type, filters, options.genres, options.languages)
    val reverse = { app.navigate(Destination.ReverseSearch) }

    LaunchedEffect(app.catalog) { options = optional(SearchOptions()) { app.catalog.searchOptions() } }
    LaunchedEffect(state) { if (text.isBlank()) focus.requestFocus() }
    LaunchedEffect(app.library) {
        saved = app.library.savedSearches()
        history = app.library.recentSearches()
    }
    LaunchedEffect(q.text) {
        if (q.text.isNotBlank()) {
            app.library.markSearch(q.text)
            history = app.library.recentSearches()
        }
    }
    fun save(query: Query, add: Boolean) {
        app.runTask {
            app.library.setSearchSaved(query, add)
            saved = app.library.savedSearches()
        }
    }
    fun clear() {
        state.text = ""
        state.selection = null
        state.choose(q.copy(text = ""))
    }
    fun submit(input: String, target: Feed = q.feed, criteria: SearchFilters = filters) {
        val word = input.trim()
        if (word.startsWith("pixiv://account", true)) {
            app.message(Res.string.desktop_failed)
            return
        }
        val link = app.actions.parseLink(word)
        val term = if (link?.type == PixivLinkType.TAG) link.tag.orEmpty() else word
        if (link?.type != PixivLinkType.TAG) app.actions.resolveLink(word)?.let { app.navigate(it); return }
        state.text = term
        val next = Query(target, term, filters = criteria)
        state.selection = null
        if (term.isNotBlank() && next == q) state.results(q).refresh++ else state.choose(next)
    }
    fun list(feed: Feed) = app.navigate(Destination.Listing(Query(feed)))
    SearchField(
        query = state.text,
        onQueryChange = { value ->
            if (value.isBlank()) clear() else {
                state.selection = null
                state.text = value
            }
        },
        onSearch = { submit(text) },
        onClear = ::clear,
        onOpenFilter = { showFilter = true },
        onOpenReverseSearch = reverse,
        showFilter = type != SearchType.USER,
        activeFilterCount = chips.size,
        fieldModifier = Modifier.focusRequester(focus).onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                submit(text)
                true
            } else false
        },
    )
    when {
        q.text.isNotBlank() && text.isNotBlank() -> {
            val snapshot = app.plan(q).savedSnapshot
            val item = Query(snapshot.type.feed, snapshot.keyword, filters = snapshot.filters)
            val isSaved = item in saved
            SearchResults(state, open, chips, isSaved, { save(item, !isSaved) }) { submit(q.text, criteria = it) }
        }
        text.isNotBlank() -> SearchSuggestions(text, open) { submit(it) }
        else -> DiscoverIdleLayout(
            hotTags = state.trending.map { it.term to it.label },
            history = history,
            historyTerm = { it },
            onRemoveHistory = { word -> app.runTask {
                app.library.removeSearch(word)
                history = app.library.recentSearches()
            } },
            onClearHistory = { app.runTask { app.library.clearSearches(); history = emptyList() } },
            onSearch = { submit(it) },
            savedSearches = saved,
            savedTerm = { it.text },
            savedLabels = {
                val target = it.feed.searchType
                listOf(stringResource(target.labelRes)) +
                    activeSearchFilters(target, it.filters ?: SearchFilters(), options.genres, options.languages).map { chip -> chip.first }
            },
            onOpenSaved = { submit(it.text, it.feed, it.filters ?: SearchFilters()) },
            onRemoveSaved = { save(it, false) },
            onOpenPixivision = { list(Feed.ARTICLES) },
            onOpenUserRanking = { list(Feed.USER_RANK) },
            onOpenAiRanking = { list(Feed.AI_RANK) },
            onOpenEraRanking = { list(Feed.ERA_RANK) },
            onOpenWallpaperRanking = { list(Feed.WALLPAPER_RANK) },
            onOpenReverseSearch = reverse,
        )
    }
    if (showFilter) FilterBottomSheet(
        filters = filters,
        type = type,
        hasQuery = text.isNotBlank() || q.text.isNotBlank(),
        toolOptions = options.tools,
        genreOptions = options.genres,
        langOptions = options.languages,
        isPremium = app.catalog.premium,
        onDismiss = { showFilter = false },
        onApply = { submit(text, criteria = it); showFilter = false },
    )
}

@Composable
private fun SearchSuggestions(text: String, open: (Work) -> Unit, submit: (String) -> Unit) {
    val app = LocalApp.current
    val link = remember(text) { app.actions.parseLink(text) }
    val number = text.toLongOrNull()?.takeIf { it > 0L && link == null }
    var tags by remember(text) { mutableStateOf(emptyList<String>()) }
    LaunchedEffect(text) {
        // 授权回调、链接与纯数字 ID 只在本地解析。
        if (link == null && number == null && text.length <= 80 && "://" !in text) {
            delay(300)
            tags = optional(emptyList()) { app.catalog.suggestions(text) }
        }
    }
    SuggestionList(
        suggestions = tags,
        parsedLink = link,
        numericId = number,
        onOpenLink = { submit(text) },
        onOpenNovel = { open(Work(it, Kind.NOVEL, "", Creator(0, ""))) },
        onOpenIllust = { open(Work(it, Kind.ILLUST, "", Creator(0, ""))) },
        onOpenUser = { open(Work(it, Kind.USER, "", Creator(it, ""))) },
        onOpenSeries = { app.navigate(Destination.Listing(Query(Feed.SERIES, id = it))) },
        onPick = submit,
    )
}

@Composable
private fun ColumnScope.SearchResults(
    state: BrowseState,
    open: (Work) -> Unit,
    chips: List<Pair<String, (SearchFilters) -> SearchFilters>>,
    isSaved: Boolean,
    toggleSave: () -> Unit,
    apply: (SearchFilters) -> Unit,
) {
    val app = LocalApp.current
    val account by app.accounts.state.collectAsState()
    val q = state.query
    val type = q.feed.searchType
    val filters = q.filters ?: SearchFilters()
    val pager = key(q.text, filters) {
        rememberPagerState(initialPage = type.ordinal) { SearchType.entries.size }
    }
    val scope = rememberCoroutineScope()
    var selecting by remember(q) { mutableStateOf(false) }
    val leave = { selecting = false }
    BackHandler(selecting, leave)
    LaunchedEffect(pager, pager.settledPage) {
        val feed = SearchType.entries[pager.settledPage].feed
        if (q.feed != feed) state.choose(q.copy(feed = feed))
    }
    if (!selecting) {
        SearchResultHeader(
            currentTab = type,
            onTab = { scope.launch { pager.animateScrollToPage(it.ordinal) } },
            supportsSelection = account.active != null && type != SearchType.USER,
            selectionMode = false,
            hasVisible = state.results(q).hasVisible,
            onSelect = { state.selection = null; selecting = true },
            isSavedSearch = isSaved,
            canSave = true,
            onSave = toggleSave,
        )
        ActiveFilterChips(chips, { apply(it(filters)) }, { apply(SearchFilters()) })
    }
    AnimatedVisibility(
        visible = !selecting && app.plan(q).mode == SearchMode.POPULAR_PREVIEW && !app.catalog.premium,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
    ) {
        PopularPreviewStrip(onSwitchToLatest = { apply(filters.withSort("date_desc")) })
    }
    HorizontalPager(pager, Modifier.weight(1f), userScrollEnabled = !selecting) { index ->
        val page = SearchType.entries[index]
        val raw = q.copy(feed = page.feed)
        val request = app.plan(raw).toRequest()
        FeedList(
            raw.copy(request = request), state.results(raw), state.selection, open,
            exitSelection = leave.takeIf { selecting && page == type },
        )
    }
}
