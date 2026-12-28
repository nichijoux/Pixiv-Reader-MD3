package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.core.ui.component.actions.WorkCards
import com.pixiv.reader.core.ui.component.layout.WorkPane
import androidx.compose.foundation.layout.fillMaxWidth
import com.pixiv.reader.core.common.model.ChannelFeeds
import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.core.ui.component.list.channelPage
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import com.pixiv.reader.feature.watchlist.WatchlistSession
import com.pixiv.reader.feature.watchlist.WatchlistSegment
import com.pixiv.reader.core.ui.component.list.asPage
import com.pixiv.reader.core.ui.component.card.seriesInfo
import com.pixiv.reader.core.ui.component.card.watchCard
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.design.localizedString
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.Feed
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.model.visibleWatches
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold

@Composable
fun <N> NovelChannels(
    pane: WorkPane<*>,
    onOpenDocument: () -> Unit,
    cards: WorkCards<N, *>,
    channels: ChannelFeeds<NovelChannel, N>,
    onSelect: (NovelChannel) -> Unit = {},
    observe: @Composable (StateFlow<PageSnapshot<N>>) -> PageSnapshot<N> = { it.collectAsState().value },
    watches: WatchlistSession,
    maskedTitle: String = localizedString(Res.string.watchlist_masked_series),
    watchError: String? = null,
    recent: @Composable () -> Unit,
    favorite: ((Work, Boolean) -> Unit)? = null,
    searchTag: (String) -> Unit = cards.pages::searchNovelTag,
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
    val pages = cards.pages
    val onOpenRanking = { pages.openList(Feed.NOVEL_RANK) }
    ListDetailScaffold(
        pane.selected, pane::close, onBack, snackbarHost = messages,
        topBar = { NovelTopBar(onOpenDocument, onOpenRanking, Modifier.heroReturnChrome()) },
        listContent = { dual ->
            Column(Modifier.fillMaxSize()) {
                NovelChannelPages(initial, readDefault, { tab ->
                    channels.select(tab.takeUnless { it == NovelChannel.WATCHLIST })
                    onSelect(tab)
                }, recent) { tab, current ->
                    if (tab == NovelChannel.WATCHLIST) {
                        val type = WatchlistSegment.NOVEL
                        val page by key(watches) { watches.state(type).collectAsState() }
                        val overrides by key(watches) { watches.overrides(true).collectAsState() }
                        val details = key(watches) { watches.info(type).collectAsState() }
                        val pulls by key(watches) { watches.refreshing.collectAsState() }
                        val visible = remember(page.items, overrides) { page.items.visibleWatches(overrides, Work::id) }
                        LaunchedEffect(watches, current) { if (current) watches.loadNovels() }
                        NovelWatchlistFeed(
                            page = page.asPage(current, watchError, visible), key = Work::id,
                            data = { it.watchCard(details.seriesInfo(it.id), maskedTitle) }, formatCharacters = cards.characters,
                            isRefreshing = type in pulls, onRefresh = { watches.loadNovels(refresh = true) },
                            onRetry = { watches.loadNovels(refresh = true) }, onLoadMore = { watches.more(type) },
                            onOpen = { if (!it.muted) pane.openSeries(it.id, dual, pages) },
                            onOpenAuthor = { if (!it.muted) pages.openUser(it.creator.id) },
                            scrollToTopKey = reselect, listState = list(tab),
                        )
                    } else {
                        NovelChannelFeed(
                            feed = channels.channelPage(tab, current, watchError, observe),
                            onRefresh = { channels.load(tab, refresh = true) },
                            onRanking = onOpenRanking.takeIf { tab == NovelChannel.RECOMMEND },
                            key = cards.id, scrollToTopKey = reselect, listState = list(tab), filterKey = filterKey to tab,
                            visible = filter?.let { accepts -> { item -> accepts(tab, item) } },
                        ) {
                            cards.PaneCard(it, pane, dual, Modifier.fillMaxWidth(), favorite = favorite, tag = searchTag)
                        }
                    }
                }
            }
        },
        detailPane = detail,
    )
}
