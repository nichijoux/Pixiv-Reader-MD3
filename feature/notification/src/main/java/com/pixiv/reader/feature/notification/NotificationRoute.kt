package com.pixiv.reader.feature.notification

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.network.model.PIXIV_MESSAGES_URL
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState

@Composable
fun NotificationRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenGroup: ((groupId: Long, title: String?) -> Unit)? = null,
    viewModel: NotificationViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val notificationHost = rememberNotificationHostState()
    NotificationPage(
        state = viewModel.paged.collectAsPagedUiState(),
        item = { it },
        groupTitle = viewModel.groupTitle,
        signedIn = viewModel.signedIn,
        onBack = onBack,
        onRetry = viewModel::load,
        onLoadMore = viewModel::loadMore,
        onOpenMessages = {
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PIXIV_MESSAGES_URL)))
            }.onFailure {
                notificationHost.show(
                    text = resources.getString(R.string.notification_open_browser_failed),
                    type = NotificationType.Error,
                )
            }
        },
    ) { item ->
        if (!item.openNotificationLink(onOpenGroup, onOpenUser, onOpenIllust, onOpenNovel)) {
            notificationHost.show(
                text = resources.getString(R.string.notification_unsupported_target),
                type = NotificationType.Info,
            )
        }
    }
}
