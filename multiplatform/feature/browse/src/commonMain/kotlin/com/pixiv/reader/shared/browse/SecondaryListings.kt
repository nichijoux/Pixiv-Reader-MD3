package com.pixiv.reader.shared.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import com.pixiv.reader.core.ui.component.list.mapRows
import com.pixiv.reader.core.common.model.ArticlePreview
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.feature.discover.ui.PixivisionLayout
import com.pixiv.reader.feature.user.ui.UserChildPage
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*

@Composable
internal fun ArticleScreen(state: BrowseState) {
    val app = LocalApp.current
    val page = catalogPage(state.query, state.results(state.query))
    val feed = page.state
    PixivisionLayout(
        onBack = app.back,
        page = feed.mapRows { ArticlePreview(it.id, it.title, it.cover, it.tags.firstOrNull(), it.date, it.link) },
        onRetry = page.retry,
        onLoadMore = page.more,
        onOpen = { url -> app.runTask(Res.string.pixivision_open_failed) { app.actions.openLink(url) } },
    )
}

@Composable
internal fun UserListing(state: BrowseState) {
    val app = LocalApp.current
    val q = state.query
    val pages = rememberUserPages(q.id, q.privateOnly)
    val menu = remember(q) { WorkMenu() }
    WorkMenuHost(menu)
    val prefs by app.library.preferences.collectAsState()
    val list = when (q.feed) {
        Feed.BOOKMARK_USERS -> UserList.BOOKMARK_USERS
        Feed.BOOKMARKS -> UserList.BOOKMARKS
        else -> UserList.FOLLOWING
    }
    UserChildPage(pages, list, app.back) { row, _ ->
        FeedCard(row, menu, prefs, false, null, { app.navigate(Destination.Detail(it)) })
    }
}
