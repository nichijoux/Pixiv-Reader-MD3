package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.feature.follow.ui.FollowUserColumn
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.sortedUsers
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ColumnScope.FollowingFeed(state: BrowseState, onOpen: (Work) -> Unit) {
    val id = state.author?.id ?: 0L
    val tabs = listOf(
        Feed.ALL_FOLLOWING to Res.string.follow_tab_all,
        (if (id == 0L) Feed.NOVEL_FOLLOWING else Feed.USER_NOVELS) to Res.string.follow_tab_novel,
        (if (id == 0L) Feed.FOLLOWING else Feed.USER_WORKS) to Res.string.follow_tab_illust,
    )
    val initial = tabs.indexOfFirst { it.first == state.query.feed }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = initial) { tabs.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(id, pager.currentPage) {
        state.choose(Query(tabs[pager.currentPage].first, id = id))
    }
    PrimaryTabRow(selectedTabIndex = pager.currentPage, containerColor = MaterialTheme.colorScheme.surface) {
        tabs.forEachIndexed { page, (_, label) ->
            Tab(selected = page == pager.currentPage, text = { Text(stringResource(label)) },
                onClick = { scope.launch { pager.animateScrollToPage(page) } })
        }
    }
    HorizontalPager(pager, Modifier.fillMaxWidth().weight(1f)) { index ->
        val query = Query(tabs[index].first, id = id)
        FeedList(query, state.results(query), state.selection, onOpen, Modifier.fillMaxSize(),
            empty = Res.string.follow_empty, following = true)
    }
}

@Composable
internal fun FollowUsers(state: BrowseState) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val scope = rememberCoroutineScope()
    val source = remember(app.catalog, state.privateUsers, prefs.blockedUsers) {
        newController(app, Query(Feed.FOLLOWING_USERS, privateOnly = state.privateUsers), prefs)
    }
    val users by source.state.collectAsState()
    LaunchedEffect(source) { source.load() }
    val sorted = remember(users.items, prefs.followSortMode, app.actions) {
        FollowSortMode.from(prefs.followSortMode).sortedUsers(
            users.items, name = { it.creator.name }, latest = { it.date }, compareNames = app.actions::compareUserNames,
        )
    }
    FollowUserColumn(
        users = sorted,
        id = { it.creator.id },
        name = { it.creator.name },
        avatar = { it.creator.avatar },
        selectedUserId = state.author?.id,
        followRestrict = if (state.privateUsers) "private" else "public",
        isLoadingUsers = users.busy,
        windowClass = currentWindowSizeClass(),
        onSelectUser = { id ->
            state.selection = null
            state.author = users.items.firstOrNull { it.creator.id == id }?.creator
        },
        onToggleFollowRestrict = {
            state.privateUsers = !state.privateUsers
            state.selection = null
            state.author = null
        },
        onLoadMoreUsers = { scope.launch { source.load(users.cursor != null) } },
        hasMore = users.cursor != null,
        retryLabel = if (users.error && !users.busy) stringResource(Res.string.retry) else null,
    )
}
