package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.common.model.UserPages
import androidx.compose.runtime.*
import com.pixiv.reader.feature.user.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*

@Composable
internal fun UserScreen(work: Work, profile: DetailSnapshot<Work>, retry: () -> Unit, close: () -> Unit) {
    val app = LocalApp.current
    val session by app.accounts.state.collectAsState()

    val id = work.id
    val self = id == session.active?.uid
    val localBlocked = id in LocalFeedFilter.current.blockedUsers
    val pages = rememberUserPages(id)
    val detail = remember(id) { workPane() }
    UserProfilePage(
        profile, pages, self, localBlocked, app.controls, app.localActions, app.remoteBlocks, app.catalog, close, retry,
        webVersion = session.connectionVersion to session.webVersion,
        onOpenCover = { app.navigate(Destination.Viewer(work.copy(cover = it))) },
        cards = desktopCards(detail.selected),
        formatCount = { app.actions.count(it.toInt()) },
        pane = detail,
        detailPane = {
            detail.Content { current ->
                if (current.kind == Kind.SERIES) {
                    NovelSeriesScreen(remember(current.id) { BrowseState(Query(Feed.SERIES, id = current.id)) }, detail::push)
                } else WorkDetail(current, close = detail::back, onRelated = detail::push, onSeries = detail::push)
            }
        },
        activeBatch = {
            app.downloads.batches.collectAsState().value.any { it.targetUserId == id && it.isActive }
        },
        excludeAdult = LocalFeedFilter.current.content.hideR18,
        startBatch = { author, options -> app.runTask { app.downloads.startBatch(author, options) } },
    )
}

@Composable
internal fun rememberUserPages(id: Long, initialPrivate: Boolean = false): UserPages<Work> {
    val app = LocalApp.current
    val session by app.accounts.state.collectAsState()

    val filter = LocalFeedFilter.current.withoutNovelLanguage()
    return key(id, app.catalog, session.generation, session.connectionVersion) {
        val scope = rememberCoroutineScope()
        val pages = remember {
            UserPages<Work>(
                scope, id, session.active?.uid ?: 0L,
                fetch = app.catalog::userPage,
                enrich = { ids, target -> app.catalog.fillSeries(target, ids, true) },
                initialFilter = filter, filterAll = true, initialPrivate = initialPrivate,
            )
        }
        LaunchedEffect(filter) { pages.filter(filter) }
        pages
    }
}
