package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import org.jetbrains.compose.resources.stringResource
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

@Composable
internal fun ColumnScope.DiscoverPane(state: BrowseState, open: (Work) -> Unit) {
    val app = LocalApp.current
    val account by app.accounts.state.collectAsState()

    val rules = state.initial.channelRules(LocalFeedFilter.current)
    val focus = remember { FocusRequester() }
    val session = remember(state, app.catalog, rules) {
        val source = app.catalog to rules
        val old = state.search
        if (old != null && state.searchSource == source) old else {
            state.searchSource = source
            app.catalog.searchSession(
                launch = { app.runTask(block = it) }, premium = app.catalog.premium,
                dateRange = app.actions::dateRange, parseLink = app.actions::parseLink, resolve = app.actions::resolveLink,
                initial = state.initial, previous = old, rules = rules, keyOf = Work::key,
            ).also { state.search = it }
        }
    }
    val input by session.input.collectAsState()
    val type by session.type.collectAsState()
    val filters by session.filters.collectAsState()
    val submitted by session.submittedSearch.collectAsState()
    val edits = app.rememberLibraryEdits()
    val scope = rememberCoroutineScope()
    val records = remember(app, edits) { SearchRecords(scope, app.library, app.localActions, edits) }

    LaunchedEffect(state) { if (input.draft.isBlank()) focus.requestFocus() }
    LaunchedEffect(state, input.submitted) {
        state.historyDelivery.take(input.submitted)?.let(records::record)
    }
    LaunchedEffect(session, submitted, filters) {
        state.searchResults = session.plan(type)?.let { state.results(it.resultsQuery()) }
        state.choose(Query(type.feed, input.submitted.orEmpty(), filters = filters))
    }
    fun submit(input: String, target: SearchType = type, criteria: SearchFilters? = null) {
        val word = input.trim()
        if (word.startsWith("pixiv://account", true)) {
            app.message(Res.string.desktop_failed)
            return
        }
        session.submitInput(app, word, target, criteria, state.pane::close)
    }
    DiscoverPage(
        session, desktopCards(state.selection), open, onSearch = { submit(it) },
        onEdit = state.pane::close,
        onApply = { if (input.changed) submit(input.draft, criteria = it) else session.applyFilters(it) },
        fieldModifier = Modifier.focusRequester(focus).onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown && (it.key == Key.Enter || it.key == Key.NumPadEnter)) {
                submit(input.draft)
                true
            } else false
        },
        records = records, trends = state.trends,
        onIdleSearch = { submit(it) }, onOpenSaved = { submit(it.keyword, it.type, it.filters) },
        canSelect = account.active != null, closeDetail = state.pane::close,
        errorLabel = stringResource(Res.string.load_more_failed_retry),
        grid = { state.results(it.resultsQuery()).grid }, list = { state.results(it.resultsQuery()).list },
        editTags = true, shown = app::shown, downloadHint = downloadHint(type == SearchType.NOVEL),
        download = { app.enqueueSelection(it) },
        report = { result ->
            app.message(if (result.failed.isEmpty()) Res.string.desktop_batch_done else Res.string.desktop_batch_remaining)
        },
    )
}
