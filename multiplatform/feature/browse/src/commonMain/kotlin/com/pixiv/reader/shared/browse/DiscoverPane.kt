package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.ColumnScope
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

private val Feed.searchType get() = searchTypeOrNull() ?: SearchType.ILLUST

private fun SearchPlan.resultsQuery() = Query(type.feed, rawWord, filters = savedSnapshot.filters, request = toRequest())
private fun SavedSearch.query() = Query(type.feed, keyword, filters = filters)

@Composable
internal fun ColumnScope.DiscoverPane(state: BrowseState, open: (Work) -> Unit) {
    val app = LocalApp.current
    val account by app.accounts.state.collectAsState()
    val preferences by app.library.preferences.collectAsState()
    val rules = remember(preferences) { preferences.feedFilter(state.initial) }
    val focus = remember { FocusRequester() }
    val session = remember(state, app.catalog, rules) {
        val source = app.catalog to rules
        val old = state.search
        if (old != null && state.searchSource == source) old else {
            val input = old?.input?.value ?: SearchInput().submit(state.initial.text)
            val type = old?.type?.value ?: state.initial.feed.searchType
            val filters = old?.filters?.value ?: state.initial.filters ?: SearchFilters()
            old?.clear()
            state.searchSource = source
            SearchSession(
                launch = { app.runTask(block = it) }, premium = app.catalog.premium,
                dateRange = app.actions::dateRange,
                source = { plan ->
                    val q = plan.resultsQuery()
                    val controller = state.results(q).controllerFor(app, q, rules)
                    SearchPage(controller.pages) { controller.select(true) }
                },
                isLink = { app.actions.parseLink(it) != null }, suggest = app.catalog::suggestions,
                initialInput = input, initialType = type, initialFilters = filters,
            ).also { state.search = it }
        }
    }
    val input by session.input.collectAsState()
    val type by session.type.collectAsState()
    val filters by session.filters.collectAsState()
    val submitted by session.submittedSearch.collectAsState()
    var options by remember(app.catalog) { mutableStateOf(SearchOptions()) }
    var saved by remember(app.library) { mutableStateOf(emptyList<Query>()) }
    var history by remember(app.library) { mutableStateOf(emptyList<String>()) }
    val reverse = { app.navigate(Destination.ReverseSearch) }

    LaunchedEffect(app.catalog) {
        com.pixiv.reader.core.common.model.optional { app.catalog.searchOptions() }?.let { options = it }
    }
    LaunchedEffect(state) { if (input.draft.isBlank()) focus.requestFocus() }
    LaunchedEffect(app.library) { saved = app.library.savedSearches() }
    LaunchedEffect(app.library, state, input.submitted) {
        state.historyDelivery.take(input.submitted)?.let { app.library.markSearch(it) }
        history = app.library.recentSearches()
    }
    LaunchedEffect(session, submitted, filters) {
        if (submitted == null) state.searchResults = null
        state.choose(Query(type.feed, input.submitted.orEmpty(), filters = filters))
    }
    fun save(query: Query, add: Boolean) {
        app.runTask {
            app.library.setSearchSaved(query, add)
            saved = app.library.savedSearches()
        }
    }
    fun submit(input: String, target: Feed = type.feed, criteria: SearchFilters? = null) {
        val word = input.trim()
        if (word.startsWith("pixiv://account", true)) {
            app.message(Res.string.desktop_failed)
            return
        }
        val link = app.actions.parseLink(word)
        val term = if (link?.type == PixivLinkType.TAG) link.tag.orEmpty() else word
        if (link?.type != PixivLinkType.TAG) app.actions.resolveLink(word)?.let { app.navigate(it); return }
        state.pane.close()
        session.submit(term, target.searchType, criteria)
    }
    fun list(feed: Feed) = app.navigate(Destination.Listing(Query(feed)))
    DiscoverPage(
        session, options, app.actions::parseLink, { submit(it) }, reverse,
        onOpenNovel = { open(Work(it, Kind.NOVEL, "", Creator(0, ""))) },
        onOpenIllust = { open(Work(it, Kind.ILLUST, "", Creator(0, ""))) },
        onOpenUser = { open(Work(it, Kind.USER, "", Creator(it, ""))) },
        onOpenSeries = { app.navigate(Destination.Listing(Query(Feed.SERIES, id = it))) },
        onEdit = state.pane::close,
        onApply = { if (input.changed) submit(input.draft, criteria = it) else session.applyFilters(it) },
        fieldModifier = Modifier.focusRequester(focus).onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                submit(input.draft)
                true
            } else false
        },
        idle = {
            DiscoverIdleLayout(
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
                savedLabels = { SavedSearch(it.text, it.feed.searchType, it.filters ?: SearchFilters()).labels(options) },
                onOpenSaved = { submit(it.text, it.feed, it.filters ?: SearchFilters()) },
                onRemoveSaved = { save(it, false) },
                onOpenPixivision = { list(Feed.ARTICLES) },
                onOpenUserRanking = { list(Feed.USER_RANK) },
                onOpenAiRanking = { list(Feed.AI_RANK) },
                onOpenEraRanking = { list(Feed.ERA_RANK) },
                onOpenWallpaperRanking = { list(Feed.WALLPAPER_RANK) },
                onOpenReverseSearch = reverse,
            )
        },
    ) {
        val plan = session.plan(type) ?: return@DiscoverPage
        val query = plan.resultsQuery()
        val results = state.results(query)
        SideEffect { state.searchResults = results }
        val controller = rememberFeedController(query, preferences, results)
        val selection by session.selection.collectAsState()
        val batch = remember(controller, selection) { selection?.let { WorkSelection(controller, it) } }
        SearchResultsPager(
            session, options, submitted?.query() in saved,
            onSave = { search, add -> save(search.query(), add) },
            hasVisible = results.hasVisible, closeDetail = state.pane::close,
            canSelect = account.active != null,
            selectionBar = { _, _ ->
                if (batch != null) BatchControls(query, batch, session::exitSelection) { session.prefetch(type, true) }
            },
        ) { page, current, active ->
            val target = if (page == type) query else session.plan(page)?.resultsQuery()
            if (target != null) FeedList(
                target, state.results(target), state.selection, open,
                selection = batch.takeIf { active != null }, currentPage = current, search = session,
            )
        }
    }
}
