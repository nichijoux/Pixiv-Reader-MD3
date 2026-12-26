package com.pixiv.reader.feature.watchlist

import com.pixiv.reader.core.interaction.RelationControls
import androidx.compose.runtime.*
import com.pixiv.reader.core.common.model.visibleWatches
import com.pixiv.reader.core.ui.component.card.SeriesCardData
import com.pixiv.reader.core.ui.component.layout.AdaptiveBackPage
import com.pixiv.reader.core.ui.component.list.asPage
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun WatchlistPage(
    session: WatchlistSession,
    mangaOnly: Boolean,
    onBack: () -> Unit,
    enrich: suspend (List<Long>, Boolean) -> Unit,
    data: @Composable (Work) -> SeriesCardData,
    characters: (Int) -> String,
    onOpenSeries: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenManga: ((Long) -> Unit)? = null,
    controls: RelationControls,
    messages: @Composable () -> Unit = {},
) {
    val type by session.segment.collectAsState()
    val manga = type == WatchlistSegment.MANGA
    val frame by key(session, type) { session.state(type).collectAsState() }
    val overrides by key(session, type) { session.overrides(!manga).collectAsState() }
    val items = remember(frame.items, overrides) { frame.items.visibleWatches(overrides, Work::id) }
    LaunchedEffect(session) { session.select(type) }
    LaunchedEffect(session, type, items) {
        val ids = items.filterNot(Work::muted).map(Work::id)
        if (ids.isNotEmpty()) enrich(ids, !manga)
    }
    AdaptiveBackPage(stringResource(Res.string.watchlist_title), onBack, snackbarHost = messages) {
        WatchlistLayout(
            manga, mangaOnly, { session.select(if (it) WatchlistSegment.MANGA else WatchlistSegment.NOVEL) },
            state = frame.asPage(content = items), key = Work::id,
            data = { row ->
                if (row.muted) SeriesCardData(title = stringResource(Res.string.watchlist_masked_series))
                else data(row)
            },
            formatCharacters = characters,
            onRetry = { session.select(type, refresh = true) },
            onLoadMore = { session.more(type) },
            onOpen = { row ->
                if (!row.muted) {
                    if (!manga) onOpenSeries(row.id)
                    else row.latestId?.takeIf { it > 0 }?.let(onOpenIllust) ?: onOpenManga?.invoke(row.id)
                }
            },
            onRemove = { if (session.canRemove(it)) controls.removeWatch(it) },
        )
    }
}
