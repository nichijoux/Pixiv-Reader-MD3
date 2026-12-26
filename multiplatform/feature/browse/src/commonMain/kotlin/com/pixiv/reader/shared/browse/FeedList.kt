package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.input.PageSelection
import com.pixiv.reader.feature.discover.ui.SearchResultList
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
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.grid.*
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.list.*
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.feature.discover.state.SearchSession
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
    empty: StringResource = Res.string.home_empty,
    selection: PageSelection<Long>? = null,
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
    val reload = { controller.request(scope, refresh = true); Unit }
    if (search == null) LaunchedEffect(controller, currentPage, results.refresh, if (local) revision else 0) {
        if (currentPage) {
            controller.request(scope, results.refresh != results.applied || local && results.localRevision != revision)
            results.localRevision = revision
            results.applied = results.refresh
        }
    }

    val items = state.items
    LaunchedEffect(results, items.isNotEmpty()) { results.hasVisible = items.isNotEmpty() }
    val selecting = selection != null
    val menu = remember(query) { WorkMenu(stored = local) }
    WorkMenuHost(menu)
    val page = state.asPage(currentPage, stringResource(Res.string.load_more_failed_retry), items)
    @Composable
    fun Card(work: Work, checked: Boolean, toggle: (() -> Unit)?, cardModifier: Modifier = Modifier) {
        val highlighted = if (toggle != null) checked else selected?.key == work.key
        FeedCard(work, menu, prefs, highlighted, toggle, open, cardModifier)
    }
    if (search != null && searchType != null) {
        SearchResultList(search, searchType, page, Work::id, selection,
            grid = results.grid, list = results.list, pinch = true,
        ) { work, _, itemModifier, checked, toggle -> Card(work, checked, toggle, itemModifier) }
        return
    }
    val images = when (query.feed) {
        Feed.HISTORY, Feed.LATER -> query.contentType == "illust"
        Feed.HOME, Feed.FOLLOWING, Feed.MANGA,
        Feed.SEARCH, Feed.BOOKMARKS, Feed.USER_WORKS, Feed.RELATED -> true
        else -> false
    }
    val novels = query.feed in listOf(Feed.NOVELS, Feed.NOVEL_FOLLOWING, Feed.SEARCH_NOVELS,
        Feed.BOOKMARK_NOVELS, Feed.USER_NOVELS) || local && query.contentType == "novel"
    val grid = results.grid
    val more = { scope.launch { controller.load(true) }; Unit }
    val refresh: () -> Unit = { if (!state.busy) results.refresh++ }
    val error = page.error
    val refreshing by key(controller) { controller.refreshing.collectAsState() }
    RefreshHapticEffect(refreshing)
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = refresh, modifier = modifier.fillMaxSize()) {
        if (!page.hasContent) {
            when {
                error != null -> ErrorBox(null, reload, Modifier.verticalScroll(rememberScrollState()))
                state.hasPage && !state.busy && query.feed == Feed.LATER -> EmptyBox(
                    stringResource(empty), hint = stringResource(Res.string.read_later_empty_hint),
                    icon = if (images) Icons.Filled.Image else Icons.AutoMirrored.Filled.MenuBook, accent = SettingAccentOrange,
                )
                state.hasPage && !state.busy -> EmptyBox(stringResource(empty),
                    Modifier.verticalScroll(rememberScrollState()))
                images -> IllustWaterfallSkeleton(minColumnWidth = 160.dp)
                novels -> NovelFeedSkeleton(showBannerHeader = false)
                else -> LoadingBox()
            }
            return@PullToRefreshBox
        }
        val cells = when {
            images -> rememberWaterfallGridCells(160.dp)
            else -> StaggeredGridCells.Fixed(1)
        }
        val bottom = LocalNavBarBottomPadding.current
        val padding = when {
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
            onLoadMore = more,
        ) { work, _ ->
            Card(work, false, null)
        }
    }
}
