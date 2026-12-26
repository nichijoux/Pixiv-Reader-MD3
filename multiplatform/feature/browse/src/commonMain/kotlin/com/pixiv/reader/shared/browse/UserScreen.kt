package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.common.model.UserPages
import com.pixiv.reader.core.common.model.UserList
import androidx.compose.runtime.*
import com.pixiv.reader.feature.user.ui.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*

@Composable
internal fun UserScreen(
    work: Work, profile: DetailSnapshot<Work>, retry: () -> Unit, close: () -> Unit, listing: BrowseState?,
) {
    val app = LocalApp.current
    val session by app.accounts.state.collectAsState()

    val id = work.id
    val self = id == session.active?.uid
    val localBlocked = id in LocalFeedFilter.current.blockedUsers
    val pages = rememberUserPages(id, listing = listing)
    val detail = listing?.pane ?: remember(id) { workPane() }
    UserProfilePage(
        profile, pages, self, localBlocked, app.controls, app.localActions, app.remoteBlocks, app.catalog, close, retry,
        webVersion = session.connectionVersion to session.webVersion,
        initial = listing?.initial?.artistList() ?: UserList.ILLUSTRATIONS,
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
internal fun rememberUserPages(id: Long, initialPrivate: Boolean = false, listing: BrowseState? = null): UserPages<Work> {
    val app = LocalApp.current
    val accounts = app.accounts.state
    val session by accounts.collectAsState()
    val catalog = app.catalog
    val owner = session.navigationOwner
    val connection = session.connectionVersion
    val filter = LocalFeedFilter.current.withoutNovelLanguage()
    return key(id, catalog, owner, connection, listing) {
        val scope = if (listing == null) rememberCoroutineScope() else app.controls.scope
        val pages = remember {
            listing?.userPages?.takeIf { it.target == id && it.isCurrent }
                ?: UserPages(
                    scope, id, owner.uid, fetch = catalog::userPage,
                    enrich = { ids, target -> catalog.fillSeries(target, ids, true) },
                    initialFilter = filter, filterAll = true, initialPrivate = initialPrivate,
                    current = { accounts.value.let { it.navigationOwner == owner && it.connectionVersion == connection } },
                ).also { listing?.userPages = it }
        }
        DisposableEffect(pages) { onDispose { pages.cancel() } }
        LaunchedEffect(filter) { pages.filter(filter) }
        pages
    }
}
