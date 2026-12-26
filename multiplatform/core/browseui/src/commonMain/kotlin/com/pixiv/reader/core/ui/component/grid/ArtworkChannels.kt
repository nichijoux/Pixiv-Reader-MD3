package com.pixiv.reader.core.ui.component.grid

import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.actions.WorkCards
import com.pixiv.reader.core.ui.component.layout.WorkPane
import com.pixiv.reader.shared.HomeFeed
import com.pixiv.reader.core.common.model.HomeSession
import com.pixiv.reader.core.common.model.ChannelFeeds
import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.core.ui.component.list.channelPage
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.runtime.collectAsState
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.feature.home.HomeTopBar
import com.pixiv.reader.feature.home.HomeSearchBar
import com.pixiv.reader.feature.home.HomeFeedPages
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.detail.SEARCH_BAR_HERO_KEY
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.detail.searchBarHeroBounds
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.list.FeedPage
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.manga.MangaContentType
import com.pixiv.reader.feature.manga.MangaTopBar

@Composable
fun <T, Tag> HomeChannels(
    pane: WorkPane<*>,
    session: HomeSession<T, Tag>,
    tab: HomeFeed,
    onSelect: (HomeFeed) -> Unit = {},
    tags: List<Tag>,
    tagKey: (Tag) -> String,
    tagLabel: (Tag) -> String,
    search: () -> Unit,
    searchTag: (String) -> Unit,
    cards: WorkCards<T, *>,
    error: String? = null,
    observe: @Composable (StateFlow<PageSnapshot<T>>) -> PageSnapshot<T> = { it.collectAsState().value },
    favorite: ((Work, Boolean) -> Unit)? = null,
    grid: @Composable (HomeFeed) -> LazyStaggeredGridState = { rememberLazyStaggeredGridState() },
    filterKey: Any? = null,
    visible: ((T) -> Boolean)? = null,
    searchModifier: Modifier = Modifier,
    searchVisible: Boolean = true,
    searchHero: Boolean = false,
    reselect: Int = 0,
    messages: @Composable () -> Unit = {},
    detail: @Composable () -> Unit,
) {
    ListDetailScaffold(
        pane.selected, pane::close, snackbarHost = messages,
        topBar = {
            HomeTopBar(tab.ordinal, { cards.pages.openList(Feed.NOTIFICATIONS) }, Modifier.heroReturnChrome(), searchVisible) { visibility ->
                HomeSearchBar(search, searchModifier.fillMaxWidth().searchBarHeroBounds(
                    SEARCH_BAR_HERO_KEY, visibility, searchHero,
                ))
            }
        },
        listContent = { dual ->
            Column(Modifier.fillMaxSize()) {
                HomeFeedPages(tab.ordinal, { index ->
                    val target = HomeFeed.entries[index]
                    session.selectTab(target)
                    onSelect(target)
                }, tags, tagKey, tagLabel, searchTag, reselect) { index, current, scroll ->
                    val key = HomeFeed.entries[index]
                    val feed = session.channels.channelPage(key, current, error, observe)
                    ArtworkFeed(feed, { session.pullRefresh(key) }, grid(key), cards.id, filterKey, visible, scroll) { row, items ->
                        cards.PaneCard(
                            row, pane, dual, visible = { items }, tag = searchTag,
                            favorite = favorite,
                        )
                    }
                }
            }
        },
        detailPane = detail,
    )
}

@Composable
fun <T> MangaChannels(
    pane: WorkPane<*>,
    tab: MangaContentType,
    channels: ChannelFeeds<MangaContentType, T>,
    onSelect: (MangaContentType) -> Unit = {},
    cards: WorkCards<T, *>,
    searchTag: (String) -> Unit = cards.pages::searchIllustTag,
    error: String? = null,
    observe: @Composable (StateFlow<PageSnapshot<T>>) -> PageSnapshot<T> = { it.collectAsState().value },
    favorite: ((Work, Boolean) -> Unit)? = null,
    grid: @Composable () -> LazyStaggeredGridState = { rememberLazyStaggeredGridState() },
    filterKey: Any? = null,
    visible: ((T) -> Boolean)? = null,
    reselect: Int = 0,
    detail: @Composable () -> Unit,
) {
    val positions = rememberSaveableStateHolder()
    val watchlist = { cards.pages.openList(Feed.WATCH_MANGA) }
    val mangaRanking = { cards.pages.openList(Feed.MANGA_RANK) }
    val illustRanking = { cards.pages.openList(Feed.ILLUST_RANK) }
    ListDetailScaffold(
        pane.selected, pane::close,
        topBar = { MangaTopBar(tab, { channels.select(it); onSelect(it) }, watchlist, mangaRanking, illustRanking, Modifier.heroReturnChrome()) },
        listContent = { dual ->
            positions.SaveableStateProvider(tab.name) {
                val ranking = when (tab) {
                    MangaContentType.MANGA -> mangaRanking
                    MangaContentType.ILLUST -> illustRanking
                    MangaContentType.UGOIRA -> null
                }
                val feed = channels.channelPage(tab, errorLabel = error, observe = observe)
                ArtworkFeed(feed, { channels.load(tab, refresh = true) }, grid(), cards.id, filterKey, visible, reselect, tab, ranking) { row, items ->
                    cards.PaneCard(
                        row, pane, dual, visible = { items }, tag = searchTag,
                        favorite = favorite,
                    )
                }
            }
        },
        detailPane = detail,
    )
}

@Composable
private fun <T> ArtworkFeed(
    feed: FeedPage<T>,
    refresh: () -> Unit,
    grid: LazyStaggeredGridState,
    id: (T) -> Long,
    filterKey: Any?,
    visible: ((T) -> Boolean)?,
    reselect: Int,
    tab: MangaContentType? = null,
    ranking: (() -> Unit)? = null,
    card: @Composable (T, List<T>) -> Unit,
) {
    val page = feed.state
    IllustrationFeed(page, feed.refreshing, refresh, feed.retry, mangaTab = tab, onOpenRanking = ranking) { banner ->
        IllustWaterfallGrid(
            page, id, feed.more, grid, filterKey = filterKey, visible = visible,
            reselect = reselect, header = banner, card = card,
        )
    }
}

@Composable
fun <T> IllustWaterfallGrid(
    page: PagedUiState<T>,
    key: (T) -> Any,
    onLoadMore: () -> Unit,
    grid: LazyStaggeredGridState = rememberLazyStaggeredGridState(),
    contentType: (T) -> Any? = { null },
    filterKey: Any? = null,
    visible: ((T) -> Boolean)? = null,
    reselect: Int = 0,
    pinch: Boolean = true,
    header: (@Composable () -> Unit)? = null,
    card: @Composable (T, List<T>) -> Unit,
) {
    val bottom = LocalNavBarBottomPadding.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    PagedWaterfallGrid(
        page = page, key = key, columns = rememberWaterfallGridCells(160.dp), contentType = contentType,
        contentPadding = PaddingValues(Spacing.md, Spacing.sm, Spacing.md, Spacing.xl + bottom),
        onLoadMore = onLoadMore, state = grid, scrollToTopKey = reselect, pinchEnabled = pinch,
        filteredCount = if (visible != null) page.items.size else 0,
        header = header, filterKey = filterKey, visible = visible, itemContent = card,
    )
}
