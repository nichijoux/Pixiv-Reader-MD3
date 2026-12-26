package com.pixiv.reader.shared.browse

import com.pixiv.reader.feature.user.ui.StoredEmpty
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.staggeredgrid.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedList(
    query: Query,
    results: Results,
    selected: Work?,
    open: (Work) -> Unit,
    modifier: Modifier = Modifier,
    empty: StringResource = Res.string.home_empty,
) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val revision by app.library.changed.collectAsState()
    val local = query.page() == BrowsePage.STORED
    val controller = rememberFeedController(query, prefs, results)
    val state by key(controller) { controller.pages.state.collectAsState() }
    val scope = rememberCoroutineScope()
    val reload: () -> Unit = { controller.request(scope, refresh = true) }
    LaunchedEffect(controller, results.refresh, if (local) revision else 0) {
        controller.request(scope, results.refresh != results.applied || local && results.localRevision != revision)
        results.localRevision = revision
        results.applied = results.refresh
    }

    val page = state.asPage(errorLabel = stringResource(Res.string.load_more_failed_retry))
    val images = when (query.feed) {
        Feed.HISTORY, Feed.LATER -> query.contentType == "illust"
        Feed.HOME, Feed.FOLLOWING, Feed.MANGA,
        Feed.SEARCH, Feed.BOOKMARKS, Feed.USER_WORKS, Feed.RELATED -> true
        else -> false
    }
    val novels = query.feed in listOf(Feed.NOVELS, Feed.NOVEL_FOLLOWING, Feed.SEARCH_NOVELS,
        Feed.BOOKMARK_NOVELS, Feed.USER_NOVELS) || local && query.contentType == "novel"
    val grid = results.grid
    val more: () -> Unit = { scope.launch { controller.load(true) } }
    val refresh: () -> Unit = { if (!state.busy) results.refresh++ }
    val error = page.error
    val refreshing by key(controller) { controller.refreshing.collectAsState() }
    RefreshHapticEffect(refreshing)
    PullToRefreshBox(isRefreshing = refreshing, onRefresh = refresh, modifier = modifier.fillMaxSize()) {
        if (!page.hasContent) {
            when {
                error != null -> ErrorBox(null, reload, Modifier.verticalScroll(rememberScrollState()))
                state.hasPage && !state.busy && local -> StoredEmpty(
                    empty, query.feed == Feed.LATER, images,
                    if (query.feed == Feed.HISTORY) Modifier.verticalScroll(rememberScrollState()) else Modifier,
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
            prefetchDistance = if (images) 8 else 5,
            onLoadMore = more,
        ) { work, _ ->
            FeedCard(work, prefs, selected?.key == work.key, null, open, stored = local)
        }
    }
}
