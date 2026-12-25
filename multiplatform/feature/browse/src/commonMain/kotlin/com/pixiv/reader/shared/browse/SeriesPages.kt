package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.common.model.visibleWatches
import com.pixiv.reader.core.ui.component.card.SeriesCardData
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.layout.AdaptiveBackPage
import com.pixiv.reader.feature.manga.MangaSeriesLayout
import com.pixiv.reader.feature.manga.MangaSeriesScaffold
import com.pixiv.reader.feature.novel.ui.NovelWatchlistFeed
import com.pixiv.reader.feature.watchlist.WatchlistLayout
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
    AdaptiveBackPage(stringResource(Res.string.watchlist_title), app.back) {
        WatchlistContent(state, state.query, false)
    }
}

@Composable
internal fun WatchlistContent(state: BrowseState, query: Query, inNovelTab: Boolean, current: Boolean = true) {
    val app = LocalApp.current
    val manga = query.feed == Feed.WATCH_MANGA
    val page = catalogPage(query, state.results(query), current)
    val notices = LocalNotificationHostState.current
    val removed = stringResource(Res.string.core_msg_watching_removed)
    val undo = stringResource(Res.string.action_undo)
    val overrides by app.watchStates(!manga).collectAsState()
    val items = enrichedSeries(page.state.items.visibleWatches(overrides) { it.id }, !manga)
    LaunchedEffect(query, state.results(query).refresh) { app.resetWatchUndo(!manga) }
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
        NovelWatchlistFeed(
            page = content,
            key = { it.id },
            data = card,
            formatCharacters = app.actions::novelCount,
            isRefreshing = page.refreshing,
            onRefresh = { if (!page.refreshing) state.results(query).refresh++ },
            onRetry = { app.resetWatchUndo(!manga); page.retry() },
            onLoadMore = page.more,
            onOpen = open,
            onOpenAuthor = { if (it.creator.id > 0) app.openDetail(it.creator.id, Kind.USER) },
        )
    } else {
        WatchlistLayout(
            manga = manga,
            mangaOnly = state.initial.feed == Feed.WATCH_MANGA,
            onSelect = { state.choose(Query(if (it) Feed.WATCH_MANGA else Feed.WATCH_NOVELS)) },
            state = content,
            key = { it.id },
            data = card,
            formatCharacters = app.actions::novelCount,
            onRetry = { app.resetWatchUndo(!manga); page.retry() },
            onLoadMore = page.more,
            onOpen = open,
            onRemove = { series ->
                app.watch(series.id, novel = !manga, enabled = false) {
                    val current = app.watchUndo(series.id, !manga)
                    notices?.show(removed, NotificationType.Info, undo) {
                        if (current()) app.watch(series.id, novel = !manga, enabled = true)
                    }
                }
            },
        )
    }
}

@Composable
internal fun MangaSeriesScreen(state: BrowseState) {
    val app = LocalApp.current
    MangaSeriesScaffold(onBack = app.back) { modifier ->
        FeedList(state.query, state.results(state.query), null, { app.navigate(Destination.Detail(it)) }, modifier)
    }
}

@Composable
internal fun MangaSeriesContent(
    series: Work,
    first: Work?,
    grid: @Composable (header: @Composable () -> Unit) -> Unit,
) {
    val app = LocalApp.current
    val watching = app.watchState(series.id, novel = false, initial = series.bookmarked)
    MangaSeriesLayout(
        coverUrl = first?.cover, title = series.title, caption = series.captionHtml ?: series.caption,
        authorId = series.creator.id.takeIf { it > 0 } ?: first?.creator?.id,
        authorName = series.creator.name, authorAvatarUrl = series.creator.avatar,
        chapters = series.pageCount, isWatchlisted = watching.isOn, isWatchlisting = watching.inFlight,
        onToggleWatchlist = {
            app.watch(series.id, novel = false, enabled = !watching.isOn) {
                app.message(if (watching.isOn) Res.string.core_msg_watching_removed else Res.string.core_msg_watching_added)
            }
        },
        onOpenIllust = { app.openDetail(it, Kind.ILLUST) },
        onOpenUser = { app.openDetail(it, Kind.USER) },
        content = grid,
    )
}
