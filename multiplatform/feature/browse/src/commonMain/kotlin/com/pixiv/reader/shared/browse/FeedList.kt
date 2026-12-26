package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Image
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ranking.ui.RankingBanner
import com.pixiv.reader.core.ranking.ui.RankingBannerSkeleton
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.grid.*
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.list.*
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.feature.discover.state.SearchSession
import com.pixiv.reader.feature.discover.ui.SearchPagedSection
import com.pixiv.reader.feature.manga.MangaContentType
import com.pixiv.reader.feature.manga.MangaSeriesHeaderSkeleton
import com.pixiv.reader.feature.novel.ui.NovelFeedSkeleton
import com.pixiv.reader.feature.novel.ui.NovelChannelFeed
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.launch

@Composable
internal fun rememberFeedController(query: Query, prefs: Preferences, results: Results): FeedController {
    val app = LocalApp.current
    val filters = remember(query, prefs) { prefs.feedFilter(query) }
    return remember(query, app.catalog, filters, results) { results.controllerFor(app, query, filters) }
}

internal fun Results.controllerFor(app: AppUi, query: Query, filters: FeedFilter): FeedController {
    val next = Triple(query, app.catalog, filters)
    if (key != next) {
        controller?.invalidate()
        key = next
        controller = FeedController(query, app.catalog, app.library, filters)
    }
    return checkNotNull(controller)
}

// collectAsState 在换流时会暂留上一个值，切换过滤规则的首帧必须直接取新控制器。
@Composable
internal fun FeedController.collectFeedState() = key(this) { state.collectAsState() }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedList(
    query: Query,
    results: Results,
    selected: Work?,
    open: (Work) -> Unit,
    modifier: Modifier = Modifier,
    banner: Feed? = null,
    empty: StringResource = Res.string.home_empty,
    selection: WorkSelection? = null,
    currentPage: Boolean = true,
    search: SearchSession? = null,
) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val revision by app.library.changed.collectAsState()
    val local = query.feed == Feed.LATER || query.feed == Feed.HISTORY
    val controller = rememberFeedController(query, prefs, results)
    val state by key(controller) { controller.pages.state.collectAsState() }
    val scope = rememberCoroutineScope()
    val searchType = query.feed.searchTypeOrNull()
    val reload = {
        if (search != null && searchType != null) search.prefetch(searchType, force = true)
        else controller.request(scope, refresh = true)
    }
    if (search == null) LaunchedEffect(controller, currentPage, results.refresh, if (local) revision else 0) {
        if (currentPage) {
            controller.request(scope, results.refresh != results.applied || local && results.localRevision != revision)
            results.localRevision = revision
            results.applied = results.refresh
        }
    }

    val items = if (query.feed == Feed.USER_NOVEL_SERIES) enrichedSeries(state.items, true) else state.items
    val series = state.header.takeIf { query.feed == Feed.MANGA_SERIES }
    LaunchedEffect(results, items.isNotEmpty()) { results.hasVisible = items.isNotEmpty() }
    val selecting = selection != null
    val menu = remember(query) { WorkMenu(stored = query.feed == Feed.HISTORY || query.feed == Feed.LATER) }
    WorkMenuHost(menu)
    val images = when (query.feed) {
        Feed.HISTORY, Feed.LATER -> query.contentType == "illust"
        Feed.HOME, Feed.FOLLOWING, Feed.MANGA,
        Feed.SEARCH, Feed.BOOKMARKS, Feed.USER_WORKS, Feed.RELATED, Feed.MANGA_SERIES -> true
        else -> false
    }
    val novels = query.feed in listOf(Feed.NOVELS, Feed.NOVEL_FOLLOWING, Feed.SEARCH_NOVELS,
        Feed.BOOKMARK_NOVELS, Feed.USER_NOVELS, Feed.SERIES) || local && query.contentType == "novel"
    val grid = results.grid
    val more = {
        if (search != null && searchType != null) search.more(searchType) else scope.launch { controller.load(true) }
        Unit
    }
    val refresh: () -> Unit = { if (!state.busy) results.refresh++ }
    val page = state.asPage(currentPage, stringResource(Res.string.load_more_failed_retry), items)
    val error = page.error
    val refreshing by key(controller) { controller.refreshing.collectAsState() }
    if (query.feed == Feed.NOVELS || query.feed == Feed.NOVEL_FOLLOWING) {
        NovelChannelFeed(
            feed = FeedPage(page, reload, more, refreshing), onRefresh = refresh,
            onRanking = if (query.feed == Feed.NOVELS) ({
                app.navigate(Destination.Listing(Query(Feed.NOVEL_RANK)))
            }) else null,
            key = Work::key, listState = results.list,
        ) { work ->
            WorkCard(work, menu, prefs.compact, work.blockKey in prefs.blockedWorks,
                selected?.key == work.key, false, null, false, open)
        }
        return
    }
    val renderGrid: @Composable ((@Composable () -> Unit)?) -> Unit = { header ->
        val cells = when {
            images -> rememberWaterfallGridCells(160.dp)
            else -> StaggeredGridCells.Fixed(1)
        }
        val bottom = LocalNavBarBottomPadding.current
        val padding = when {
            query.feed == Feed.USER_WORKS || query.feed == Feed.BOOKMARKS && query.id > 0 ->
                PaddingValues(Spacing.md, Spacing.xs, Spacing.md, Spacing.xl + bottom)
            query.feed in listOf(Feed.USER_NOVELS, Feed.USER_NOVEL_SERIES, Feed.USER_MANGA_SERIES, Feed.RELATED_USERS) ->
                PaddingValues(Spacing.lg, Spacing.xs, Spacing.lg, Spacing.xl + bottom)
            query.feed == Feed.USER_RANK -> PaddingValues(Spacing.lg, Spacing.sm, Spacing.lg, Spacing.lg + bottom)
            images -> PaddingValues(Spacing.md, Spacing.sm, Spacing.md, Spacing.xl + bottom)
            else -> PaddingValues(Spacing.lg, Spacing.lg, Spacing.lg, Spacing.lg + bottom)
        }
        PagedWaterfallGrid(
            page = page,
            key = { it.key },
            contentType = { it.kind },
            columns = cells,
            state = grid,
            contentPadding = padding,
            verticalSpacing = if (images) Spacing.sm else Spacing.smPlus,
            pinchEnabled = images,
            selecting = selecting,
            prefetchDistance = if (images) 8 else 5,
            header = header,
            onLoadMore = more,
        ) { work, _ ->
            val highlighted = if (selection != null) work.id in selection.selected.keys else selected?.key == work.key
            val click = if (selection != null) selection::toggle else open
            if (work.isImage || work.isNovel) {
                WorkCard(work, menu, prefs.compact, work.blockKey in prefs.blockedWorks, highlighted,
                    selecting, null, false, click)
            } else {
                RowCard(work, highlighted, selecting, click)
            }
        }
    }
    if (query.feed == Feed.HOME || query.feed == Feed.FOLLOWING || query.feed == Feed.MANGA) {
        val mangaTab = when {
            query.feed == Feed.MANGA -> MangaContentType.MANGA
            query.contentType == "ugoira" -> MangaContentType.UGOIRA
            banner == Feed.ILLUST_RANK -> MangaContentType.ILLUST
            else -> null
        }
        IllustrationFeed(
            page = page,
            isRefreshing = refreshing,
            onRefresh = refresh,
            onRetry = reload,
            modifier = modifier,
            mangaTab = mangaTab,
            onOpenRanking = banner?.let { feed -> { app.navigate(Destination.Listing(Query(feed))) } },
            content = renderGrid,
        )
        return
    }
    if (search != null && searchType != null) {
        val status by search.status(searchType).collectAsState()
        SearchPagedSection(
            page, status, reload, more,
            skeleton = { if (images) IllustWaterfallSkeleton() else if (novels) NovelFeedSkeleton(false) else LoadingBox() },
            hasActiveFilters = query.filters != com.pixiv.reader.feature.discover.state.SearchFilters(),
            onClearFilters = { search.applyFilters(com.pixiv.reader.feature.discover.state.SearchFilters(), force = true) },
        ) { _, _, _, _ -> renderGrid(null) }
        return
    }
    RefreshHapticEffect(refreshing)
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = refresh, modifier = modifier.fillMaxSize()) {
        if (!page.hasContent && series == null) {
            when {
                error != null -> ErrorBox(null, reload, Modifier.verticalScroll(rememberScrollState()))
                state.hasPage && !state.busy && query.feed == Feed.LATER -> EmptyBox(
                    stringResource(empty), hint = stringResource(Res.string.read_later_empty_hint),
                    icon = if (images) Icons.Filled.Image else Icons.AutoMirrored.Filled.MenuBook, accent = SettingAccentOrange,
                )
                state.hasPage && !state.busy -> EmptyBox(stringResource(empty),
                    Modifier.verticalScroll(rememberScrollState()))
                images -> IllustWaterfallSkeleton(
                    minColumnWidth = 160.dp,
                    header = when {
                        query.feed == Feed.MANGA_SERIES -> ({ MangaSeriesHeaderSkeleton() })
                        banner != null -> ({ RankingBannerSkeleton() })
                        else -> null
                    },
                )
                novels -> NovelFeedSkeleton(showBannerHeader = banner != null)
                else -> LoadingBox()
            }
            return@PullToRefreshBox
        }
        if (series != null) {
            MangaSeriesContent(series, items.firstOrNull(), renderGrid)
        } else {
            renderGrid(if (banner != null) ({ RankBanner(banner) }) else null)
        }
    }
}

@Composable
private fun RankBanner(feed: Feed) {
    val app = LocalApp.current
    val desc = when (feed) {
        Feed.MANGA_RANK -> Res.string.manga_ranking_banner_desc
        Feed.NOVEL_RANK -> Res.string.novel_ranking_banner_desc
        else -> Res.string.illust_ranking_banner_desc
    }
    RankingBanner(stringResource(feed.label()), stringResource(desc),
        onClick = { app.navigate(Destination.Listing(Query(feed))) })
}
