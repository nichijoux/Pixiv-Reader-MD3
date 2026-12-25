package com.pixiv.reader.shared.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.pixiv.reader.core.network.model.PIXIV_MESSAGES_URL
import com.pixiv.reader.feature.notification.NotificationPage
import com.pixiv.reader.feature.notification.openNotificationLink
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*

@Composable
internal fun NotificationScreen(state: BrowseState) {
    val app = LocalApp.current
    val query = state.query
    val session by app.accounts.state.collectAsState()
    val signedIn = session.active != null
    val inGroup = query.id != 0L
    val page = catalogPage(query, state.results(query), current = signedIn)
    NotificationPage(
        state = page.state,
        item = { it.notice },
        onBack = app.back,
        onRetry = page.retry,
        onLoadMore = page.more,
        groupTitle = query.text.takeIf { inGroup },
        signedIn = signedIn,
        onOpenMessages = {
            app.runTask(Res.string.notification_open_browser_failed) {
                app.actions.openLink(PIXIV_MESSAGES_URL)
            }
        },
    ) { item ->
        val handled = item.openNotificationLink(
            onOpenGroup = if (inGroup) null else { id, title ->
                app.navigate(Destination.Listing(Query(Feed.NOTIFICATIONS, title.orEmpty(), id = id)))
            },
            onOpenUser = { id -> app.openDetail(id, Kind.USER) },
            onOpenIllust = { id -> app.openDetail(id, Kind.ILLUST) },
            onOpenNovel = { id -> app.openDetail(id, Kind.NOVEL) },
        )
        if (!handled) app.message(Res.string.notification_unsupported_target)
    }
}
