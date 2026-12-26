package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.feature.watchlist.WatchlistPage
import com.pixiv.reader.feature.watchlist.WatchlistSegment
import com.pixiv.reader.feature.watchlist.WatchlistSession
import com.pixiv.reader.feature.manga.MangaSeriesPage
import com.pixiv.reader.core.ui.component.card.seriesCard
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.flow.MutableStateFlow

@Composable
internal fun enrichedSeries(items: List<Work>, novels: Boolean): List<Work> {
    val app = LocalApp.current
    val target = remember(app.catalog, novels) { MutableStateFlow(emptyMap<Long, SeriesDetailInfo>()) }
    val info by target.collectAsState()
    LaunchedEffect(target, items) {
        val ids = items.filter { it.kind == Kind.SERIES && it.novelSeries == novels }.map { it.id }
        if (ids.isNotEmpty()) app.catalog.fillSeries(target, ids, novels)
    }
    return remember(items, info) {
        items.map { series ->
            if (series.kind != Kind.SERIES || series.novelSeries != novels) return@map series
            val details = info[series.id] ?: return@map series
            series.copy(
                cover = details.coverUrl ?: series.cover,
                caption = series.caption.ifBlank { details.caption.orEmpty() },
                wordCount = series.wordCount.takeIf { it > 0 } ?: details.totalChars,
                concluded = series.concluded ?: details.isConcluded,
                date = series.date.ifBlank { details.updatedAt.orEmpty() },
            )
        }
    }
}

@Composable
internal fun WatchlistScreen(state: BrowseState) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val account by app.accounts.state.collectAsState()
    val mangaOnly = state.initial.feed == Feed.WATCH_MANGA
    val notices = LocalNotificationHostState.current
    val removed = stringResource(Res.string.core_msg_watching_removed)
    val undo = stringResource(Res.string.action_undo)
    val filter = remember(prefs) { prefs.feedFilter(state.query) }
    key(app.catalog, account.generation, account.connectionVersion, filter) {
        val scope = rememberCoroutineScope()
        val initial = if (state.query.feed == Feed.WATCH_MANGA) WatchlistSegment.MANGA else WatchlistSegment.NOVEL
        val session = remember {
            WatchlistSession(
                scope, initial,
                fetch = { novel, cursor ->
                    val page = app.catalog.fetch(Query(if (novel) Feed.WATCH_NOVELS else Feed.WATCH_MANGA), cursor)
                    PageBatch(page.items, page.cursor)
                },
                overrides = app::watchStates, resetUndo = app::resetWatchUndo,
                accepts = { filter.accepts(state.query, it) },
            )
        }
        val type by session.segment.collectAsState()
        LaunchedEffect(type) {
            state.choose(Query(if (type == WatchlistSegment.MANGA) Feed.WATCH_MANGA else Feed.WATCH_NOVELS))
        }
        val info = remember(type) { MutableStateFlow(emptyMap<Long, SeriesDetailInfo>()) }
        val details by key(info) { info.collectAsState() }
        WatchlistPage(
            session, mangaOnly, app.back,
            enrich = { ids, novel -> app.catalog.fillSeries(info, ids, novel) },
            data = { it.seriesCard(details[it.id]) },
            characters = app.actions::novelCount,
            onOpenSeries = { app.navigate(Destination.Listing(Query(Feed.SERIES, id = it))) },
            onOpenIllust = { app.openDetail(it, Kind.ILLUST) },
            onOpenManga = { app.navigate(Destination.Listing(Query(Feed.MANGA_SERIES, id = it))) },
            onRemove = { series ->
                val novel = series.novelSeries
                app.watch(series.id, novel, false) {
                    val current = app.watchUndo(series.id, novel)
                    notices?.show(removed, NotificationType.Info, undo) {
                        if (current()) app.watch(series.id, novel, true)
                    }
                }
            },
        )
    }
}

@Composable
internal fun MangaSeriesScreen(state: BrowseState) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val q = state.query
    val session = rememberSeriesSession(q)
    val series by key(session) { session.detail.collectAsState() }
    val watch = app.watchState(q.id, novel = false, initial = series?.bookmarked == true)
    val menu = remember(q) { WorkMenu() }
    WorkMenuHost(menu)
    key(session) {
        MangaSeriesPage(
            session = session, watching = watch, onBack = app.back,
            toggleWatch = {
                app.watch(q.id, novel = false, enabled = !watch.isOn) {
                    app.message(if (watch.isOn) Res.string.core_msg_watching_removed else Res.string.core_msg_watching_added)
                }
            },
            onOpenIllust = { app.openDetail(it, Kind.ILLUST) },
            onOpenUser = { app.openDetail(it, Kind.USER) },
            authorId = { it.creator.id },
        ) { row, _ ->
            FeedCard(row, menu, prefs, false, null, { app.navigate(Destination.Detail(it)) })
        }
    }
}
