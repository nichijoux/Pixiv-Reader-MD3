package com.pixiv.reader.shared.browse

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.list.PagedFeedLayout
import com.pixiv.reader.feature.notification.NotificationList
import com.pixiv.reader.feature.notification.NotificationTalkCard
import com.pixiv.reader.feature.notification.openNotificationLink
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.LocalApp
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun NotificationScreen(state: BrowseState) {
    val app = LocalApp.current
    val query = state.query
    val inGroup = query.id > 0L
    val page = catalogPage(query, state.results(query))
    val title = when {
        !inGroup -> stringResource(Res.string.notification_title)
        query.text.isNotBlank() -> query.text
        else -> stringResource(Res.string.notification_group_title)
    }
    Scaffold(
        topBar = { BackTopAppBar(title = title, onBack = app.back, singleLineOverflow = TextOverflow.Clip) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            Column(Modifier.fillMaxSize()) {
                if (!inGroup) NotificationTalkCard(
                    title = stringResource(Res.string.notification_talk_entry),
                    desc = stringResource(Res.string.notification_talk_desc),
                    onClick = {
                        app.runTask(Res.string.notification_open_browser_failed) {
                            app.actions.openLink("https://www.pixiv.net/message.php")
                        }
                    },
                )
                PagedFeedLayout(page.state, stringResource(Res.string.notification_empty), page.retry, Modifier.weight(1f)) {
                    NotificationList(
                        items = it.items.mapNotNull { work -> work.notice }, inGroup = inGroup,
                        hasMore = it.hasMore, isLoadingMore = it.isLoadingMore, error = it.error, onLoadMore = page.more,
                    ) { item ->
                        if (!inGroup && item.groupUnread != null) {
                            app.navigate(Destination.Listing(Query(Feed.NOTIFICATIONS, item.groupTitle.orEmpty(), id = item.id)))
                        } else {
                            val handled = openNotificationLink(item.target,
                                { id -> app.openDetail(id, Kind.USER) },
                                { id -> app.openDetail(id, Kind.ILLUST) },
                                { id -> app.openDetail(id, Kind.NOVEL) },
                            )
                            if (!handled) app.message(Res.string.notification_unsupported_target)
                        }
                    }
                }
            }
        }
    }
}
