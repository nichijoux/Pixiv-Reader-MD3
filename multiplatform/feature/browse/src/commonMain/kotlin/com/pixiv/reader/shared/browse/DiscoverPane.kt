package com.pixiv.reader.shared.browse

import org.jetbrains.compose.resources.stringResource
import com.pixiv.reader.feature.bookmark.SearchBatchBar
import com.pixiv.reader.core.interaction.WorkBatch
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

    LaunchedEffect(app.catalog) {
        com.pixiv.reader.core.common.model.optional { app.catalog.searchOptions() }?.let { options = it }
    }
    LaunchedEffect(state) { if (input.draft.isBlank()) focus.requestFocus() }
    LaunchedEffect(state, input.submitted) {
        state.historyDelivery.take(input.submitted)?.let(records::record)
    }
    LaunchedEffect(session, submitted, filters) {
        state.searchResults = session.plan(type)?.let { state.results(it.resultsQuery()) }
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
        records = records, hotTags = state.trending.map { it.term to it.label },
        onIdleSearch = { submit(it) }, onOpenSaved = { submit(it.keyword, it.type.feed, it.filters) },
        work = { it }, canSelect = account.active != null, closeDetail = state.pane::close,
        errorLabel = stringResource(Res.string.load_more_failed_retry),
        grid = { state.results(it.resultsQuery()).grid }, list = { state.results(it.resultsQuery()).list },
        selectionBar = { page, selection, visible, items ->
            val novel = page == SearchType.NOVEL
            val batch = remember(selection) { WorkBatch(scope, app::interactionVersion) }
            DisposableEffect(batch) { onDispose { batch.cancel() } }
            SearchBatchBar(
                session, selection, visible, items, { it }, app.relations, batch,
                defaultPrivate = { preferences.privateFavorites }, shown = app::shown,
                loadTags = { app.catalog.bookmarkTags(novel, it) }, downloadHint = downloadHint(novel),
                download = { app.enqueueSelection(it) },
                report = { result ->
                    app.message(if (result.failed.isEmpty()) Res.string.desktop_batch_done else Res.string.desktop_batch_remaining)
                },
            )
        },
    ) { work, _, modifier, checked, toggle ->
        val highlighted = if (toggle != null) checked else state.selection?.key == work.key
        FeedCard(work, preferences, highlighted, toggle, open, modifier)
    }
}
