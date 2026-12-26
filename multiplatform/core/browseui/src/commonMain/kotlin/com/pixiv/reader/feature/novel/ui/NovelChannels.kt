package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.PageActions
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.model.visibleWatches
import com.pixiv.reader.core.ui.component.card.SeriesCardData
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold
import com.pixiv.reader.core.ui.component.list.FeedPage

@Composable
fun <N, S> NovelChannels(
    selected: Any?,
    onClose: () -> Unit,
    onOpenDocument: () -> Unit,
    pages: PageActions,
    onSelect: (NovelChannel) -> Unit,
    onRefresh: (NovelChannel) -> Unit,
    novels: @Composable (NovelChannel, Boolean) -> FeedPage<N>,
    id: (N) -> Long,
    watched: @Composable (Boolean) -> FeedPage<S>,
    watchId: (S) -> Long,
    watchStates: @Composable () -> Map<Long, ToggleUiState>,
    series: @Composable (S) -> SeriesCardData,
    characters: (Int) -> String,
    onOpenSeries: (S, Boolean) -> Unit,
    onOpenAuthor: (S) -> Unit,
    recent: @Composable () -> Unit,
    card: @Composable (N, Boolean) -> Unit,
    onBack: (() -> Unit)? = null,
    messages: @Composable () -> Unit = {},
    initial: NovelChannel = NovelChannel.RECOMMEND,
    readDefault: (suspend () -> NovelChannel)? = null,
    reselect: Int = 0,
    list: @Composable (NovelChannel) -> LazyListState = { rememberLazyListState() },
    filterKey: Any? = null,
    filter: ((NovelChannel, N) -> Boolean)? = null,
    detail: @Composable () -> Unit,
) {
    val onOpenRanking = { pages.openList(Feed.NOVEL_RANK) }
    ListDetailScaffold(
        selected, onClose, onBack, snackbarHost = messages,
        topBar = { NovelTopBar(onOpenDocument, onOpenRanking, Modifier.heroReturnChrome()) },
        listContent = { pane ->
            Column(Modifier.fillMaxSize()) {
                NovelChannelPages(initial, readDefault, onSelect, recent) { tab, current ->
                    if (tab == NovelChannel.WATCHLIST) {
                        val page = watched(current)
                        val visible = page.state.items.visibleWatches(watchStates(), watchId)
                        NovelWatchlistFeed(
                            page = page.state.copy(items = visible), key = watchId, data = series, formatCharacters = characters,
                            isRefreshing = page.refreshing, onRefresh = { onRefresh(tab) }, onRetry = page.retry,
                            onLoadMore = page.more, onOpen = { onOpenSeries(it, pane) }, onOpenAuthor = onOpenAuthor,
                            scrollToTopKey = reselect, listState = list(tab),
                        )
                    } else {
                        NovelChannelFeed(
                            feed = novels(tab, current), onRefresh = { onRefresh(tab) },
                            onRanking = onOpenRanking.takeIf { tab == NovelChannel.RECOMMEND },
                            key = id, scrollToTopKey = reselect, listState = list(tab), filterKey = filterKey to tab,
                            visible = filter?.let { accepts -> { item -> accepts(tab, item) } },
                        ) { card(it, pane) }
                    }
                }
            }
        },
        detailPane = detail,
    )
}
