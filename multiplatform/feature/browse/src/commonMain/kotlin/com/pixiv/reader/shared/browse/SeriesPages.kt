package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.ui.component.card.SeriesCardData
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.list.PagedFeedLayout
import com.pixiv.reader.feature.manga.MangaSeriesHeader
import com.pixiv.reader.feature.watchlist.NovelWatchlistList
import com.pixiv.reader.feature.watchlist.WatchlistLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.jetbrains.compose.resources.stringResource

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
    Scaffold(
        topBar = { BackTopAppBar(title = stringResource(Res.string.watchlist_title), onBack = app.back) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            WatchlistContent(state, state.query, false)
        }
    }
}

@Composable
internal fun WatchlistContent(state: BrowseState, query: Query, inNovelTab: Boolean) {
    val app = LocalApp.current
    val manga = query.feed == Feed.WATCH_MANGA
    val page = catalogPage(query, state.results(query))
    val notices = LocalNotificationHostState.current
    val removed = stringResource(Res.string.core_msg_watching_removed)
    val undo = stringResource(Res.string.action_undo)
    val hidden = remember(query) { mutableStateMapOf<Long, Boolean>() }
    val items = enrichedSeries(page.state.items, !manga).filter { it.id !in hidden }
    val content = page.state.copy(items = items)
    val card: @Composable (Work) -> SeriesCardData = { series ->
        SeriesCardData(
            series.title, series.caption, series.cover, series.pageCount, series.wordCount, series.concluded,
            series.creator.name, series.creator.avatar, series.date.take(10),
        )
    }
    val open: (Work) -> Unit = { series ->
        when {
            !manga -> app.navigate(Destination.Listing(Query(Feed.SERIES, id = series.id)))
            series.latestId != null -> series.latestId?.let { app.openDetail(it, Kind.ILLUST) }
            else -> app.navigate(Destination.Listing(Query(Feed.MANGA_SERIES, id = series.id)))
        }
    }
    if (inNovelTab) {
        PagedFeedLayout(content, stringResource(Res.string.novel_watchlist_empty), page.retry) {
            NovelWatchlistList(it, { series -> series.id }, card, app.actions::novelCount, page.more, open)
        }
    } else {
        WatchlistLayout(
            manga = manga,
            mangaOnly = state.initial.feed == Feed.WATCH_MANGA,
            onSelect = { state.choose(Query(if (it) Feed.WATCH_MANGA else Feed.WATCH_NOVELS)) },
            state = content,
            key = { it.id },
            data = card,
            formatCharacters = app.actions::novelCount,
            onRetry = page.retry,
            onLoadMore = page.more,
            onOpen = open,
            onRemove = { series ->
                hidden[series.id] = true
                app.runTask {
                    try {
                        app.catalog.watch(series.id, false, false)
                        notices?.show(removed, NotificationType.Info, undo) {
                            app.runTask {
                                app.catalog.watch(series.id, false, true)
                                hidden.remove(series.id)
                            }
                        }
                    } catch (error: Exception) {
                        hidden.remove(series.id)
                        throw error
                    }
                }
            },
        )
    }
}

@Composable
internal fun MangaSeriesScreen(state: BrowseState) {
    val app = LocalApp.current
    Scaffold(
        topBar = { BackTopAppBar(title = stringResource(Res.string.manga_series_title), onBack = app.back) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        FeedList(state.query, state.results(state.query), null, { app.navigate(Destination.Detail(it)) },
            Modifier.padding(padding))
    }
}

@Composable
internal fun MangaHeader(series: Work, first: Work?) {
    val app = LocalApp.current
    var watched by remember(series.id, series.bookmarked) { mutableStateOf(series.bookmarked) }
    var busy by remember(series.id) { mutableStateOf(false) }
    MangaSeriesHeader(
        coverUrl = first?.cover, title = series.title, caption = series.captionHtml ?: series.caption,
        authorId = series.creator.id.takeIf { it > 0 } ?: first?.creator?.id,
        authorName = series.creator.name, authorAvatarUrl = series.creator.avatar,
        chapters = series.pageCount, isWatchlisted = watched, isWatchlisting = busy,
        onToggleWatchlist = {
            if (!busy) {
                busy = true
                app.runTask {
                    try {
                        app.catalog.watch(series.id, false, !watched)
                        watched = !watched
                        app.message(if (watched) Res.string.core_msg_watching_added else Res.string.core_msg_watching_removed)
                    } finally {
                        busy = false
                    }
                }
            }
        },
        onOpenIllust = { app.openDetail(it, Kind.ILLUST) },
        onOpenUser = { app.openDetail(it, Kind.USER) },
    )
}
