package com.pixiv.reader.shared.browse

import androidx.compose.runtime.Composable
import com.pixiv.reader.feature.notification.NotificationPage
import com.pixiv.reader.feature.notification.openNotificationLink
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*

@Composable
internal fun NotificationScreen(state: BrowseState) {
    val app = LocalApp.current
    val query = state.query
    val inGroup = query.id > 0L
    val page = catalogPage(query, state.results(query))
    NotificationPage(
        state = page.state,
        item = { it.notice },
        onBack = app.back,
        onRetry = page.retry,
        onLoadMore = page.more,
        groupTitle = query.text.takeIf { inGroup },
        onOpenMessages = {
            app.runTask(Res.string.notification_open_browser_failed) {
                app.actions.openLink("https://www.pixiv.net/message.php")
            }
        },
    ) { item ->
        if (!inGroup && item.groupUnread != null) {
            app.navigate(Destination.Listing(Query(Feed.NOTIFICATIONS, item.groupTitle.orEmpty(), id = item.id)))
        } else {
            val handled = openNotificationLink(
                item.target,
                { id -> app.openDetail(id, Kind.USER) },
                { id -> app.openDetail(id, Kind.ILLUST) },
                { id -> app.openDetail(id, Kind.NOVEL) },
            )
            if (!handled) app.message(Res.string.notification_unsupported_target)
        }
    }
}
