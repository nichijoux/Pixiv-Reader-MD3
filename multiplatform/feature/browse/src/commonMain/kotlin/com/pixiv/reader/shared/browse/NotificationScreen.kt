package com.pixiv.reader.shared.browse

import androidx.compose.runtime.remember
import com.pixiv.reader.feature.notification.NotificationFeed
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
        results.inbox?.takeIf { it.first == source }?.second ?: app.catalog.inbox(
            query.id.takeUnless { it == 0L }, query.text,
            current = { app.accounts.state.value.let { it.active != null && it.generation == source.second } },
        ).also { results.inbox = source to it }
    }

    NotificationFeed(
        inbox, app.back,
        pages = app, allowGroups = query.id == 0L,
        onOpenMessages = { url ->
            app.runTask(Res.string.notification_open_browser_failed) { app.actions.openLink(url) }
        },
        unsupported = { app.message(Res.string.notification_unsupported_target) },
    )
}
