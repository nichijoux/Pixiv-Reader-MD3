package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.sortedUsers
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.feature.follow.data.FollowType
import com.pixiv.reader.feature.follow.ui.FollowTimelinePages
import com.pixiv.reader.feature.follow.data.FollowSession
import com.pixiv.reader.feature.follow.data.FollowState
import com.pixiv.reader.feature.follow.data.followRows
import com.pixiv.reader.feature.follow.ui.FollowUserColumn
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.launch

@Composable
internal fun ColumnScope.FollowingFeed(state: BrowseState, onOpen: (Work) -> Unit) {
    val id = state.author?.id ?: 0L
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    val filters = remember(prefs) { prefs.feedFilter(Query(Feed.ALL_FOLLOWING)) }
    val session = remember(state, app.catalog) {
        state.following?.takeIf { it.first === app.catalog }?.second ?: FollowSession(
            launch = { app.runTask(block = it) },
            create = { author, rules -> app.catalog.following(author ?: 0L, rules) },
            authorLimit = 12,
        ).also { state.following = app.catalog to it }
    }
    val author = id.takeIf { it > 0L }
    LaunchedEffect(session, filters, author) { session.select(author, filters) }
    val timeline by session.timeline.collectAsState()
    val current by session.selectedUserId.collectAsState()
    val snapshot = key(timeline) { timeline?.state?.collectAsState()?.value } ?: FollowState()
    val menu = remember(timeline) { WorkMenu() }
    WorkMenuHost(menu)
    fun feed(type: FollowType) = when (type) {
        FollowType.ALL -> Feed.ALL_FOLLOWING
        FollowType.NOVEL -> if (id == 0L) Feed.NOVEL_FOLLOWING else Feed.USER_NOVELS
        FollowType.ILLUST -> if (id == 0L) Feed.FOLLOWING else Feed.USER_WORKS
    }
    val initial = FollowType.entries.indexOfFirst { feed(it) == state.query.feed }.coerceAtLeast(0)
    val pager = rememberPagerState(initialPage = initial) { FollowType.entries.size }
    LaunchedEffect(id, pager.currentPage) {
        state.choose(Query(feed(FollowType.entries[pager.currentPage]), id = id))
    }
    FollowTimelinePages(
        pager, if (current == author) snapshot else FollowState(), author, filters,
        rows = { items, type, owner -> items.followRows(type, owner, Work::isNovel) { it.creator.id } },
        key = Work::key, request = session::request, modifier = Modifier.weight(1f),
        grid = { type -> state.results(Query(feed(type), id = id)).grid },
    ) { work, _ ->
        WorkCard(work, menu, prefs.compact, work.blockKey in prefs.blockedWorks,
            state.selection?.key == work.key, false, null, true, onOpen)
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
    val users by source.collectFeedState()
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
            state.pane.close()
            state.author = users.items.firstOrNull { it.creator.id == id }?.creator
        },
        onToggleFollowRestrict = {
            state.privateUsers = !state.privateUsers
            state.pane.close()
            state.author = null
        },
        onLoadMoreUsers = { scope.launch { source.load(users.cursor != null) } },
        hasMore = users.cursor != null,
        retryLabel = if (users.error && !users.busy) stringResource(Res.string.retry) else null,
    )
}
