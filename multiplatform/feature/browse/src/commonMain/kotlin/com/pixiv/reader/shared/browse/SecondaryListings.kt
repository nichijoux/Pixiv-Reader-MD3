package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.list.CreatorColumn
import com.pixiv.reader.core.ui.component.list.PagedFeedLayout
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.common.model.ArticlePreview
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.feature.discover.ui.PixivisionLayout
import com.pixiv.reader.feature.user.ui.UserRestrictedLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ArticleScreen(state: BrowseState) {
    val app = LocalApp.current
    val page = catalogPage(state.query, state.results(state.query))
    val feed = page.state
    PixivisionLayout(
        onBack = app.back,
        page = PagedUiState(
            feed.items.map { ArticlePreview(it.id, it.title, it.cover, it.tags.firstOrNull(), it.date, it.link) },
            feed.isLoading, feed.isLoadingMore, feed.hasMore, feed.error, feed.isStale,
        ),
        onRetry = page.retry,
        onLoadMore = page.more,
        onOpen = { url -> app.runTask(Res.string.pixivision_open_failed) { app.actions.openLink(url) } },
    )
}

@Composable
internal fun UserListing(state: BrowseState) {
    val app = LocalApp.current
    val session by app.accounts.state.collectAsState()
    val q = state.query
    if (q.feed == Feed.BOOKMARK_USERS) {
        Scaffold(
            topBar = { BackTopAppBar(title = stringResource(Res.string.illust_bookmark_users_title), onBack = app.back) },
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
        ) { padding ->
            AdaptiveContentBox(modifier = Modifier.padding(padding)) { People(state, true) }
        }
        return
    }
    val works = q.feed == Feed.BOOKMARKS
    val list = if (works) UserList.BOOKMARKS else UserList.FOLLOWING
    val request = UserListRequest(list, q.id, session.active?.uid ?: 0L, q.privateOnly)
    UserRestrictedLayout(
        titleRes = if (works) Res.string.user_bookmarks_title else Res.string.user_following_title,
        onBack = app.back,
        isSelf = request.canSelectVisibility,
        restrict = request.restrict,
        onSelect = { if (request.canSelectVisibility) state.choose(q.copy(privateOnly = it == "private")) },
    ) {
        if (works) {
            FeedList(q, state.results(q), null, { app.navigate(Destination.Detail(it)) },
                Modifier.weight(1f), empty = Res.string.user_bookmarks_empty)
        } else {
            People(state, false)
        }
    }
}

@Composable
private fun People(state: BrowseState, fromBookmarks: Boolean) {
    val app = LocalApp.current
    val page = catalogPage(state.query, state.results(state.query))
    val empty = if (fromBookmarks) Res.string.illust_bookmark_users_empty else Res.string.user_following_empty
    PagedFeedLayout(page.state, stringResource(empty), page.retry, Modifier.fillMaxSize()) {
        CreatorColumn(it, { user -> user.id }, page.more, fromBookmarks) { row ->
            RowCard(row, selected = false, selecting = false) { user -> app.navigate(Destination.Detail(user)) }
        }
    }
}
