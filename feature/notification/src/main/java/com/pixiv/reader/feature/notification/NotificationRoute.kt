package com.pixiv.reader.feature.notification

import com.pixiv.reader.shared.PageActions
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState

@Composable
fun NotificationRoute(
    onBack: () -> Unit,
    pages: PageActions,
    allowGroups: Boolean,
    viewModel: NotificationViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val resources = LocalResources.current
    val notificationHost = rememberNotificationHostState()
    NotificationFeed(
        viewModel.inbox, onBack, pages, allowGroups,
        scope = viewModel.scope,
        onOpenMessages = { url ->
            runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
            }.onFailure {
                notificationHost.show(
                    text = resources.getString(R.string.notification_open_browser_failed),
                    type = NotificationType.Error,
                )
            }
        },
        unsupported = {
            notificationHost.show(resources.getString(R.string.notification_unsupported_target), NotificationType.Info)
        },
    )
}
