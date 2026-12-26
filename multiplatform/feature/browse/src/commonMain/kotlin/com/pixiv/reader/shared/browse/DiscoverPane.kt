package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import com.pixiv.reader.feature.discover.state.*
import com.pixiv.reader.feature.discover.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*

private val Feed.searchType get() = searchTypeOrNull() ?: SearchType.ILLUST

private fun SearchPlan.resultsQuery() = Query(type.feed, rawWord, filters = savedSnapshot.filters, request = toRequest())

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
    val edits = app.rememberLibraryEdits()
    val scope = rememberCoroutineScope()
    val records = remember(app, edits) { SearchRecords(scope, app.library, app.localActions, edits) }
    val saved by records.saved.collectAsState()

    LaunchedEffect(app.catalog) {
        com.pixiv.reader.core.common.model.optional { app.catalog.searchOptions() }?.let { options = it }
    }
    LaunchedEffect(state) { if (input.draft.isBlank()) focus.requestFocus() }
    LaunchedEffect(state, input.submitted) {
        state.historyDelivery.take(input.submitted)?.let(records::record)
    }
    LaunchedEffect(session, submitted, filters) {
        if (submitted == null) state.searchResults = null
        state.choose(Query(type.feed, input.submitted.orEmpty(), filters = filters))
    }
    fun submit(input: String, target: Feed = type.feed, criteria: SearchFilters? = null) {
        val word = input.trim()
        if (word.startsWith("pixiv://account", true)) {
            app.message(Res.string.desktop_failed)
            return
        }
        app.searchOrOpen(word, app.actions.resolveLink(word)) { term ->
            state.pane.close()
            session.submit(term, target.searchType, criteria)
        }
    }
    DiscoverPage(
        session, options, app.actions::parseLink, { submit(it) }, app, open,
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
                records = records,
                history = records.recent.collectAsState().value,
                savedSearches = saved,
                options = options,
                onSearch = { submit(it) },
                onOpenSaved = { submit(it.keyword, it.type.feed, it.filters) },
                pages = app,
            )
        },
    ) {
        val plan = session.plan(type) ?: return@DiscoverPage
        val query = plan.resultsQuery()
        val results = state.results(query)
        SideEffect { state.searchResults = results }
        val controller = rememberFeedController(query, preferences, results)
        SearchResultsPager(
            session, options, submitted in saved, onSave = records::setSaved,
            hasVisible = results.hasVisible, closeDetail = state.pane::close,
            canSelect = account.active != null,
            selectionBar = { _, selection ->
                BatchControls(controller, selection, session::exitSelection)
            },
        ) { page, current, active ->
            val target = if (page == type) query else session.plan(page)?.resultsQuery()
            if (target != null) FeedList(
                target, state.results(target), state.selection, open,
                selection = active, currentPage = current, search = session,
            )
        }
    }
}
