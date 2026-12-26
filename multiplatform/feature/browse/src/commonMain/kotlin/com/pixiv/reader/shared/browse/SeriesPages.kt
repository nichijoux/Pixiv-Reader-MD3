package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.feature.watchlist.WatchlistPage
import com.pixiv.reader.feature.watchlist.WatchlistSegment
import com.pixiv.reader.feature.watchlist.WatchlistSession
import com.pixiv.reader.feature.manga.MangaSeriesPage
import androidx.compose.runtime.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*

@Composable
internal fun rememberWatches(state: BrowseState, embedded: Boolean): WatchlistSession {
    val app = LocalApp.current
    val account by app.accounts.state.collectAsState()
    val scope = rememberCoroutineScope()
    val query = if (embedded) Query(Feed.WATCH_NOVELS) else state.initial
    val rules = query.channelRules(LocalFeedFilter.current)
    return remember(state, app, account.generation, account.connectionVersion, rules) {
        val initial = if (state.query.feed == Feed.WATCH_MANGA) WatchlistSegment.MANGA else WatchlistSegment.NOVEL
        WatchlistSession(
            scope, initial,
            fetch = app.catalog::watchlist,
            overrides = app.relations::watchStates, resetUndo = app.relations::resetWatchUndo,
            enrich = { ids, target, novel, _ -> app.catalog.fillSeries(target, ids, novel) },
            createPage = {
                if (embedded) state.results(query).controllerFor(app, query, rules).pages
                else PageController(keyOf = Work::id, accepts = { rules.accepts(query, it) })
            },
            showRefreshError = true,
        )
    }
}

@Composable
internal fun WatchlistScreen(state: BrowseState) {
    val app = LocalApp.current
    val session = rememberWatches(state, embedded = false)
    val type by session.segment.collectAsState()
    LaunchedEffect(type) {
        state.choose(Query(if (type == WatchlistSegment.MANGA) Feed.WATCH_MANGA else Feed.WATCH_NOVELS))
    }
    WatchlistPage(
        session, state.initial.feed == Feed.WATCH_MANGA, app.back, characters = app.actions::novelCount,
        onOpenSeries = app::openSeries, onOpenIllust = app::openIllust, onOpenManga = app::openMangaSeries,
        controls = app.controls,
    )
}

@Composable
internal fun MangaSeriesScreen(state: BrowseState) {
    val app = LocalApp.current
    val q = state.query
    val session = rememberSeriesSession(q)
    key(session) {
        MangaSeriesPage(
            session, app.controls, desktopCards(), authorId = { it.creator.id },
        )
    }
}
