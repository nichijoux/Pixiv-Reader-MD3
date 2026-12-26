package com.pixiv.reader.shared.browse

import com.pixiv.reader.feature.user.ui.WorkFeed
import com.pixiv.reader.feature.user.ui.StoredEmpty
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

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
    val local = query.page() == BrowsePage.STORED
    val feed = catalogPage(query, results)
    val images = when (query.feed) {
        Feed.HISTORY, Feed.LATER -> query.contentType == "illust"
        Feed.HOME, Feed.FOLLOWING, Feed.MANGA,
        Feed.SEARCH, Feed.BOOKMARKS, Feed.USER_WORKS, Feed.RELATED -> true
        else -> false
    }
    val novels = query.feed in listOf(Feed.NOVELS, Feed.NOVEL_FOLLOWING, Feed.SEARCH_NOVELS,
        Feed.BOOKMARK_NOVELS, Feed.USER_NOVELS) || local && query.contentType == "novel"
    WorkFeed(
        feed.state, Work::key, images, novels, modifier, results.grid, results.list,
        contentType = Work::kind, pinch = images, compactHeader = query.feed == Feed.USER_RANK,
        onRetry = feed.retry, onLoadMore = feed.more, refreshing = feed.refreshing,
        refresh = { if (!feed.state.isLoading && !feed.state.isLoadingMore) results.refresh++ },
        empty = { scroll ->
            if (local) StoredEmpty(empty, query.feed == Feed.LATER, images, if (query.feed == Feed.LATER) Modifier else scroll)
            else EmptyBox(stringResource(empty), scroll)
        },
    ) { work, _, item ->
        FeedCard(work, prefs, selected?.key == work.key, null, open, item, stored = local)
    }
}
