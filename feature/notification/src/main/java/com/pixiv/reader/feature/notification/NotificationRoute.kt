package com.pixiv.reader.feature.notification

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.api.model.NotificationItem
import com.pixiv.reader.core.network.model.toInboxItem
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState

/**
 * 通知中心（/v1/notification/list）。`view_more != null` 的行是分组头，点击进子列表页。
 */
@Composable
fun NotificationRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenGroup: (groupId: Long, title: String?) -> Unit,
    viewModel: NotificationViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val notificationHost = rememberNotificationHostState()
    NotificationPage(
        state = viewModel.paged.collectAsPagedUiState(),
        item = { it.toInboxItem() },
        onBack = onBack,
        onRetry = viewModel::load,
        onLoadMore = viewModel::loadMore,
        onOpenMessages = {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.pixiv.net/message.php")))
            }.onFailure {
                notificationHost.show(
                    text = resources.getString(R.string.notification_open_browser_failed),
                    type = NotificationType.Error,
                )
            }
        },
    ) { item ->
        if (item.groupUnread != null) {
            onOpenGroup(item.id, item.groupTitle)
        } else if (!openNotificationLink(item.target, onOpenUser, onOpenIllust, onOpenNovel)) {
            notificationHost.show(
                text = resources.getString(R.string.notification_unsupported_target),
                type = NotificationType.Info,
            )
        }
    }
}

internal fun openNotificationTarget(
    item: NotificationItem,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
): Boolean = openNotificationLink(item.target_url, onOpenUser, onOpenIllust, onOpenNovel)
