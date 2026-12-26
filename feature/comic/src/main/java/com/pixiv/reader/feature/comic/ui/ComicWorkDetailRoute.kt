package com.pixiv.reader.feature.comic.ui

import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.comic.state.ComicWorkDetailViewModel

/** 免费章节点进阅读器，付费章节只提示锁定（服务端 sales_type 决定）。 */
@Composable
fun ComicWorkDetailRoute(
    onBack: () -> Unit,
    onOpenReader: (Long) -> Unit,
    viewModel: ComicWorkDetailViewModel = hiltViewModel(),
) {
    val notificationHost = rememberNotificationHostState()
    ComicWorkPage(
        viewModel.controller, onBack, onRead = { onOpenReader(it.id) },
        formatLikes = { formatCount(it.toLong()) },
        parseColor = { Color(AndroidColor.parseColor(it)) },
        onLocked = { notificationHost.show(it, type = NotificationType.Info) },
        snackbarHost = { NotificationHost(notificationHost, modifier = Modifier.navigationBarsPadding()) },
    )
}
