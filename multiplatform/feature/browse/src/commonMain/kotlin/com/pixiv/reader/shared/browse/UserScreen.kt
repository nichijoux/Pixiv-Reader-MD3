package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.UserPages
import androidx.compose.runtime.*
import com.pixiv.reader.core.ui.component.layout.PaneSelection
import com.pixiv.reader.feature.user.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*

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
    val detail = remember(id) { PaneSelection<Work> { left, right -> left.key == right.key } }
    val selected = detail.selected?.takeIf { user != null }
    UserProfilePage(
        profile, pages, self, localBlocked, app.controls, app.localActions, app.remoteBlocks, app.catalog, close, retry,
        webVersion = session.connectionVersion to session.webVersion,
        onOpenCover = { app.navigate(Destination.Viewer(work.copy(cover = it))) },
        navigation = app,
        formatCount = { app.actions.count(it.toInt()) },
        formatCharacters = app.actions::novelCount,
        pane = detail,
        preview = { item, _ -> item },
        card = { row, _, _, modifier, open ->
            FeedCard(row, prefs, selected?.key == row.key, null, open, modifier)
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
                onStart = { options ->
                    app.runTask { app.downloads.startBatch(author, options) }
                },
                onOpenDownloads = app::openDownloads,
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
