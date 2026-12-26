package com.pixiv.reader.feature.fanbox.ui

import androidx.compose.ui.platform.LocalContext
import com.pixiv.reader.core.common.format.formatFileSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.fanbox.state.FanboxViewModel

@Composable
fun FanboxHomeRoute(
    onBack: () -> Unit,
    onOpenPost: (String) -> Unit,
    onOpenWeb: (String, String) -> Unit,
    onOpenImage: (String, String) -> Unit,
    viewModel: FanboxViewModel = hiltViewModel(),
) {
    val host = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, host)
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.resume() }
    val context = LocalContext.current
    FanboxHomeLayout(
        viewModel.session, onBack, onOpenPost, onOpenWeb,
        onOpenImage = { _, url, name -> onOpenImage(url, name) },
        onExternal = { context.openFanboxExternal(it) },
        formatBytes = ::formatFileSize, formatMetric = { formatCount(it.toLong()) },
        snackbarHost = { NotificationHost(host, modifier = Modifier.navigationBarsPadding()) },
    )
}
