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
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.ranking.ui.RankingBanner
import com.pixiv.reader.core.ranking.ui.RankingBannerSkeleton
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.grid.*
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.list.*
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.manga.MangaContentType
import com.pixiv.reader.feature.manga.MangaSeriesHeaderSkeleton
import com.pixiv.reader.feature.novel.ui.NovelFeedSkeleton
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
    return remember(query, app.catalog, filters, results) {
        val key = Triple(query, app.catalog, filters)
        if (results.key != key) {
            results.controller?.invalidate()
            results.key = key
            results.controller = FeedController(query, app.catalog, app.library, filters)
        }
        checkNotNull(results.controller)
    }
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
    following: Boolean = false,
    currentPage: Boolean = true,
) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val revision by app.library.changed.collectAsState()
    val local = query.feed == Feed.LATER || query.feed == Feed.HISTORY
    val controller = rememberFeedController(query, prefs, results)
    val state by controller.collectFeedState()
    val scope = rememberCoroutineScope()
    val reload = { scope.launch { controller.load() }; Unit }
    LaunchedEffect(controller, results.refresh, if (local) revision else 0) {
        if (!controller.state.value.loaded || results.refresh != results.applied ||
            local && results.localRevision != revision) {
            controller.load()
            results.localRevision = revision
            results.applied = results.refresh
        }
    }

    val items = if (query.feed == Feed.USER_NOVEL_SERIES) enrichedSeries(state.items, true) else state.items
    val series = state.series.takeIf { query.feed == Feed.MANGA_SERIES }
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
    val compact = currentWindowSizeClass() == WindowSizeClass.Compact
    val novels = query.feed in listOf(Feed.NOVELS, Feed.NOVEL_FOLLOWING, Feed.SEARCH_NOVELS,
        Feed.BOOKMARK_NOVELS, Feed.USER_NOVELS, Feed.SERIES) || local && query.contentType == "novel"
    val grid = results.grid
    val more = { scope.launch { controller.load(true) }; Unit }
    val refresh: () -> Unit = { if (!state.busy) results.refresh++ }
    val error = if (state.error) stringResource(Res.string.load_more_failed_retry) else null
    val refreshing = state.busy && results.applied != results.refresh
    val renderGrid: @Composable ((@Composable () -> Unit)?) -> Unit = { header ->
        val cells = when {
            following -> if (compact) StaggeredGridCells.Fixed(1) else StaggeredGridCells.Adaptive(240.dp)
            images -> rememberWaterfallGridCells(160.dp)
            else -> StaggeredGridCells.Fixed(1)
        }
        val edge = if (compact) Spacing.smPlus else Spacing.md
        val bottom = LocalNavBarBottomPadding.current
        val padding = when {
            query.feed == Feed.USER_WORKS || query.feed == Feed.BOOKMARKS && query.id > 0 ->
                PaddingValues(Spacing.md, Spacing.xs, Spacing.md, Spacing.xl + bottom)
            query.feed in listOf(Feed.USER_NOVELS, Feed.USER_NOVEL_SERIES, Feed.USER_MANGA_SERIES, Feed.RELATED_USERS) ->
                PaddingValues(Spacing.lg, Spacing.xs, Spacing.lg, Spacing.xl + bottom)
            query.feed == Feed.USER_RANK -> PaddingValues(Spacing.lg, Spacing.sm, Spacing.lg, Spacing.lg + bottom)
            following -> PaddingValues(edge, edge, edge, Spacing.lg + bottom)
            images -> PaddingValues(Spacing.md, Spacing.sm, Spacing.md, Spacing.xl + bottom)
            else -> PaddingValues(Spacing.lg, Spacing.lg, Spacing.lg, Spacing.lg + bottom)
        }
        PagedWaterfallGrid(
            page = PagedUiState(items, !state.loaded, state.busy, currentPage && state.cursor != null, error),
            key = { it.key },
            contentType = { it.kind },
            columns = cells,
            state = grid,
            contentPadding = padding,
            verticalSpacing = if (following && compact || !following && !images) Spacing.smPlus else Spacing.sm,
            pinchEnabled = images && !following && !selecting,
            prefetchDistance = if (following && compact || !following && !images) 5 else 8,
            header = header,
            onLoadMore = more,
        ) { work ->
            val highlighted = if (selection != null) work.key in selection.keys else selected?.key == work.key
            val click = if (selection != null) selection::toggle else open
            if (work.isImage || work.isNovel) {
                WorkCard(work, menu, prefs.compact, work.blockKey in prefs.blockedWorks, highlighted,
                    selecting, null, following, click)
            } else {
                RowCard(work, highlighted, selecting, click)
            }
        }
    }
    if (!following && (query.feed == Feed.HOME || query.feed == Feed.FOLLOWING || query.feed == Feed.MANGA)) {
        val mangaTab = when {
            query.feed == Feed.MANGA -> MangaContentType.MANGA
            query.contentType == "ugoira" -> MangaContentType.UGOIRA
            banner == Feed.ILLUST_RANK -> MangaContentType.ILLUST
            else -> null
        }
        IllustrationFeed(
            loading = state.busy || !state.loaded && !state.error,
            hasContent = items.isNotEmpty() || state.loaded && !state.busy && state.cursor != null,
            error = error,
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
    RefreshHapticEffect(refreshing)
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = refresh, modifier = modifier.fillMaxSize()) {
        if (items.isEmpty() && series == null && (state.busy || !state.loaded || state.cursor == null)) {
            when {
                state.error -> ErrorBox(null, reload, Modifier.verticalScroll(rememberScrollState()))
                state.loaded && !state.busy && query.feed == Feed.LATER -> EmptyBox(
                    stringResource(empty), hint = stringResource(Res.string.read_later_empty_hint),
                    icon = if (images) Icons.Filled.Image else Icons.AutoMirrored.Filled.MenuBook, accent = SettingAccentOrange,
                )
                state.loaded && !state.busy -> EmptyBox(stringResource(empty),
                    Modifier.verticalScroll(rememberScrollState()))
                following || images -> IllustWaterfallSkeleton(
                    minColumnWidth = if (following) 240.dp else 160.dp,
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
