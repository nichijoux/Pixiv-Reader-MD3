package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.sortedUsers
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.ui.component.list.RefreshHapticEffect
import com.pixiv.reader.core.ui.component.list.projectPage
import com.pixiv.reader.feature.follow.ui.FollowFeedLayout
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.feature.follow.data.FollowType
import com.pixiv.reader.feature.follow.ui.FollowPages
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
    val scope = rememberCoroutineScope()
    val all = Query(Feed.ALL_FOLLOWING, id = id)
    val results = state.results(all)
    val filters = remember(prefs) { prefs.feedFilter(all) }
    val timeline = remember(results, filters, app.catalog) {
        val key = Triple(all, app.catalog, filters)
        if (results.key != key) {
            results.key = key
            results.timeline = app.catalog.following(id, filters)
        }
        checkNotNull(results.timeline)
    }
    val snapshot by key(timeline) { timeline.state.collectAsState() }
    LaunchedEffect(timeline) { if (!timeline.state.value.loaded) timeline.load() }
    RefreshHapticEffect(snapshot.refreshing)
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
    FollowPages(pager, Modifier.weight(1f), snapshot.refreshing, {
        scope.launch { timeline.load(refresh = true) }
    }) { type, current ->
        val query = Query(feed(type), id = id)
        val items = remember(snapshot.items, type) {
            when (type) {
                FollowType.ALL -> snapshot.items
                FollowType.NOVEL -> snapshot.items.filter { it.isNovel }
                FollowType.ILLUST -> snapshot.items.filter { it.isImage }
            }
        }
        val page = projectPage(
            items, snapshot.loaded, snapshot.busy && !snapshot.refreshing, snapshot.hasMore(type),
            if (snapshot.hasError(type)) stringResource(Res.string.load_more_failed_retry) else null, current,
        )
        val more = { scope.launch { timeline.load(type) }; Unit }
        FollowFeedLayout(
            page = page, rawCount = items.size, filterKey = filters,
            isCompact = currentWindowSizeClass() == WindowSizeClass.Compact, scrollToTopKey = 0,
            onLoadMore = more, onRetry = more, key = Work::key, grid = state.results(query).grid,
        ) { work ->
            WorkCard(work, menu, prefs.compact, work.blockKey in prefs.blockedWorks,
                state.selection?.key == work.key, false, null, true, onOpen)
        }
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
