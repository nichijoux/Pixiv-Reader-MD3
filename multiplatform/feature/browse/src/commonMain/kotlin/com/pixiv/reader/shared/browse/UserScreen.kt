package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserPages
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.core.interaction.FilterTarget
import androidx.compose.runtime.*
import com.pixiv.reader.core.ui.component.layout.PaneSelection
import com.pixiv.reader.feature.user.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import kotlinx.coroutines.CancellationException

@Composable
internal fun UserScreen(work: Work, profile: DetailSnapshot<Work>, retry: () -> Unit, close: () -> Unit) {
    val app = LocalApp.current
    val session by app.accounts.state.collectAsState()
    val prefs by app.library.preferences.collectAsState()
    val id = work.id
    val user = profile.work?.authorInfo?.takeIf { it.id == id && !work.muted }
    val self = id == session.active?.uid
    val localBlocked = id in prefs.blockedUsers
    val pages = rememberUserPages(id)
    val menu = remember(id) { WorkMenu() }
    WorkMenuHost(menu)
    val detail = remember(id) { PaneSelection<Work> { left, right -> left.key == right.key } }
    val selected = detail.selected?.takeIf { user != null }
    val blocks by app.remoteBlocks.states.collectAsState()
    var available by remember(id, session.webVersion, session.connectionVersion) { mutableStateOf(false) }
    val remoteBlock = blocks[id]?.isOn.takeIf { available }
    val blocking = blocks[id]?.inFlight == true
    LaunchedEffect(id, self, user != null, app.catalog, session.webVersion, session.connectionVersion) {
        if (user == null) {
            available = false
            return@LaunchedEffect
        }
        if (!self) available = try {
            app.remoteBlocks.load(id) { app.catalog.isUserBlocked(id) } != null
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }
    fun toggleBlock() {
        val next = !(remoteBlock ?: return)
        if (blocking) return
        app.runTask(Res.string.user_block_failed) {
            app.remoteBlocks.change(id, next) { app.catalog.changeUserBlock(id, next) }.getOrThrow()
        }
    }
    fun open(item: Work, pane: Boolean) {
        when {
            item.kind == Kind.USER -> app.navigate(Destination.Detail(item))
            item.kind == Kind.SERIES && !item.novelSeries ->
                app.navigate(Destination.Listing(Query(Feed.MANGA_SERIES, id = item.id)))
            else -> detail.open(item, pane) { current ->
                if (current.kind == Kind.SERIES) {
                    app.navigate(Destination.Listing(Query(Feed.SERIES, id = current.id)))
                } else app.navigate(Destination.Detail(current))
            }
        }
    }
    UserProfilePage(
        profile, pages, self, work.creator.followed, app.busy("follow:$id"), localBlocked,
        remoteBlock == true, remoteBlock == null || blocking, close, retry,
        toggleFollow = { app.follow(work.creator, privateOnly = it) },
        toggleBlock = ::toggleBlock,
        toggleLocalBlock = {
            app.runTask { app.localActions.filter(FilterTarget.Author(id, work.creator.name), !localBlocked) }
        },
        onOpenCover = { app.navigate(Destination.Viewer(work.copy(cover = it))) },
        onOpenUserBookmarks = { app.navigate(Destination.Listing(Query(Feed.BOOKMARKS, id = id))) },
        onOpenUserFollowing = { app.navigate(Destination.Listing(Query(Feed.FOLLOWING_USERS, id = id))) },
        formatCount = { app.actions.count(it.toInt()) },
        formatCharacters = app.actions::novelCount,
        selected = selected, closeDetail = detail::close, backDetail = detail::back,
        openSeries = ::open,
        openAuthor = { app.openDetail(it, Kind.USER) },
        card = { row, _, dual, modifier ->
            FeedCard(row, menu, prefs, selected?.key == row.key, null, { open(it, dual) }, modifier)
        },
        detailPane = {
            detail.Content { current ->
                if (current.kind == Kind.SERIES) {
                    NovelSeriesScreen(remember(current.id) { BrowseState(Query(Feed.SERIES, id = current.id)) }, detail::push)
                } else WorkDetail(current, close = detail::back, onRelated = detail::push, onSeries = detail::push)
            }
        },
        batch = { author, dismiss ->
            val batches by app.downloads.batches.collectAsState()
            UserBatchDownloadLayout(
                user = author,
                activeBatch = batches.any { it.targetUserId == id && it.isActive },
                defaultExcludeR18 = prefs.hideAdult,
                defaultLimit = 20,
                onStart = { options ->
                    dismiss()
                    app.runTask { app.downloads.startBatch(author, options) }
                },
                onOpenDownloads = { app.navigate(Destination.Downloads) },
                onDismiss = dismiss,
            )
        },
    )
}

@Composable
internal fun rememberUserPages(id: Long, initialPrivate: Boolean = false): UserPages<Work> {
    val app = LocalApp.current
    val session by app.accounts.state.collectAsState()
    val prefs by app.library.preferences.collectAsState()
    val filter = remember(prefs) { prefs.feedFilter(Query(Feed.USER_WORKS)) }
    return key(id, app.catalog, session.generation, session.connectionVersion) {
        val scope = rememberCoroutineScope()
        val pages = remember {
            UserPages<Work>(
                scope, id, session.active?.uid ?: 0L, { it },
                fetch = { request, cursor ->
                    val result = app.catalog.fetch(request.query(), cursor)
                    PageBatch(result.items, result.cursor)
                },
                enrich = { ids, target -> app.catalog.fillSeries(target, ids, true) },
                initialFilter = filter, filterAll = true, initialPrivate = initialPrivate,
            )
        }
        LaunchedEffect(filter) { pages.filter(filter) }
        pages
    }
}

private fun UserListRequest.query(): Query {
    val feed = when (list) {
        UserList.ILLUSTRATIONS, UserList.MANGA -> Feed.USER_WORKS
        UserList.NOVELS -> Feed.USER_NOVELS
        UserList.NOVEL_SERIES -> Feed.USER_NOVEL_SERIES
        UserList.MANGA_SERIES -> Feed.USER_MANGA_SERIES
        UserList.RELATED -> Feed.RELATED_USERS
        UserList.BOOKMARK_USERS -> Feed.BOOKMARK_USERS
        UserList.FOLLOWING -> Feed.FOLLOWING_USERS
        UserList.BOOKMARKS -> Feed.BOOKMARKS
        UserList.BOOKMARK_NOVELS -> Feed.BOOKMARK_NOVELS
    }
    return Query(feed, id = target, contentType = when (list) {
        UserList.MANGA -> "manga"
        UserList.ILLUSTRATIONS -> "illust"
        else -> ""
    }, privateOnly = restrict == "private")
}
