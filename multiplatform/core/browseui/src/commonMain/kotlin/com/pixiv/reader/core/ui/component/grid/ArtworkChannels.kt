package com.pixiv.reader.core.ui.component.grid

import com.pixiv.reader.shared.HomeFeed
import com.pixiv.reader.core.common.model.HomeSession
import com.pixiv.reader.core.common.model.ChannelFeeds
import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.core.ui.component.list.channelPage
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.runtime.collectAsState
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.PageActions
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
    selected: Any?,
    onClose: () -> Unit,
    session: HomeSession<T, Tag>,
    tab: HomeFeed,
    onSelect: (HomeFeed) -> Unit = {},
    tags: List<Tag>,
    tagKey: (Tag) -> String,
    tagLabel: (Tag) -> String,
    search: () -> Unit,
    searchTag: (String) -> Unit,
    pages: PageActions,
    error: String? = null,
    observe: @Composable (StateFlow<PageSnapshot<T>>) -> PageSnapshot<T> = { it.collectAsState().value },
    id: (T) -> Long,
    card: @Composable (T, List<T>, Boolean) -> Unit,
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
        selected, onClose, snackbarHost = messages,
        topBar = {
            HomeTopBar(tab.ordinal, { pages.openList(Feed.NOTIFICATIONS) }, Modifier.heroReturnChrome(), searchVisible) { visibility ->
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
                    ArtworkFeed(feed, { session.pullRefresh(key) }, grid(key), id, filterKey, visible, scroll) { row, items ->
                        card(row, items, dual)
                    }
                }
            }
        },
        detailPane = detail,
    )
}

@Composable
fun <T> MangaChannels(
    selected: Any?,
    onClose: () -> Unit,
    tab: MangaContentType,
    channels: ChannelFeeds<MangaContentType, T>,
    onSelect: (MangaContentType) -> Unit = {},
    pages: PageActions,
    error: String? = null,
    observe: @Composable (StateFlow<PageSnapshot<T>>) -> PageSnapshot<T> = { it.collectAsState().value },
    id: (T) -> Long,
    card: @Composable (T, List<T>, Boolean) -> Unit,
    grid: @Composable () -> LazyStaggeredGridState = { rememberLazyStaggeredGridState() },
    filterKey: Any? = null,
    visible: ((T) -> Boolean)? = null,
    reselect: Int = 0,
    detail: @Composable () -> Unit,
) {
    val positions = rememberSaveableStateHolder()
    val watchlist = { pages.openList(Feed.WATCH_MANGA) }
    val mangaRanking = { pages.openList(Feed.MANGA_RANK) }
    val illustRanking = { pages.openList(Feed.ILLUST_RANK) }
    ListDetailScaffold(
        selected, onClose,
        topBar = { MangaTopBar(tab, { channels.select(it); onSelect(it) }, watchlist, mangaRanking, illustRanking, Modifier.heroReturnChrome()) },
        listContent = { dual ->
            positions.SaveableStateProvider(tab.name) {
                val ranking = when (tab) {
                    MangaContentType.MANGA -> mangaRanking
                    MangaContentType.ILLUST -> illustRanking
                    MangaContentType.UGOIRA -> null
                }
                val feed = channels.channelPage(tab, errorLabel = error, observe = observe)
                ArtworkFeed(feed, { channels.load(tab, refresh = true) }, grid(), id, filterKey, visible, reselect, tab, ranking) { row, items ->
                    card(row, items, dual)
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
        val bottom = LocalNavBarBottomPadding.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        PagedWaterfallGrid(
            page = page, key = id, columns = rememberWaterfallGridCells(160.dp),
            contentPadding = PaddingValues(Spacing.md, Spacing.sm, Spacing.md, Spacing.xl + bottom),
            onLoadMore = feed.more, state = grid, scrollToTopKey = reselect, pinchEnabled = true,
            filteredCount = if (visible != null) page.items.size else 0,
            header = banner, filterKey = filterKey, visible = visible, itemContent = card,
        )
    }
}
