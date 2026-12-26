package com.pixiv.reader.feature.comic.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.comic.state.ComicHomeViewModel

@Composable
fun ComicHomeRoute(
    onBack: () -> Unit,
    onOpenWork: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    viewModel: ComicHomeViewModel = hiltViewModel(),
) {
    val notificationHost = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHost)
    ComicHomeLayout(onBack, onOpenWork, onOpenSearch, viewModel.home) {
        NotificationHost(notificationHost, modifier = Modifier.navigationBarsPadding())
    }
}
