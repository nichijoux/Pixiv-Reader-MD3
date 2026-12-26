package com.pixiv.reader.shared.browse

import androidx.compose.runtime.remember
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.feature.notification.NotificationFeed
import com.pixiv.reader.feature.notification.InboxController
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*

@Composable
internal fun NotificationScreen(state: BrowseState) {
    val app = LocalApp.current
    val query = state.query
    val session by app.accounts.state.collectAsState()
    val results = state.results(query)
    val source = Triple(app.catalog, session.generation, session.connectionVersion)
    val inbox = remember(results, source) {
        results.inbox?.takeIf { it.first == source }?.second ?: InboxController(
            query.id.takeUnless { it == 0L }, query.text,
            signedIn = { app.accounts.state.value.let { it.active != null && it.generation == source.second } },
        ) { _, cursor ->
            val page = source.first.fetch(query, cursor)
            PageBatch(page.items.mapNotNull(Work::notice), page.cursor)
        }.also { results.inbox = source to it }
    }

    NotificationFeed(
        inbox, app.back,
        onOpenUser = { app.openDetail(it, Kind.USER) },
        onOpenIllust = { app.openDetail(it, Kind.ILLUST) },
        onOpenNovel = { app.openDetail(it, Kind.NOVEL) },
        onOpenGroup = { id, title ->
            app.navigate(Destination.Listing(Query(Feed.NOTIFICATIONS, title.orEmpty(), id = id)))
        },
        onOpenMessages = { url ->
            app.runTask(Res.string.notification_open_browser_failed) { app.actions.openLink(url) }
        },
        unsupported = { app.message(Res.string.notification_unsupported_target) },
    )
}
