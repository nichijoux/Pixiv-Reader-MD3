package com.pixiv.reader.feature.comic.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.comic.state.ComicSearchViewModel

@Composable
fun ComicSearchRoute(
    onBack: () -> Unit,
    onOpenWork: (Long) -> Unit,
    viewModel: ComicSearchViewModel = hiltViewModel(),
) {
    val notificationHost = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHost)
    ComicSearchLayout(onBack, onOpenWork, viewModel.controller) {
        NotificationHost(notificationHost, modifier = Modifier.navigationBarsPadding())
    }
}
