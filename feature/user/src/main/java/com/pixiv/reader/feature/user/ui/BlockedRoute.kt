package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.shared.PageActions
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.user.state.BlockedViewModel

@Composable
fun BlockedRoute(
    pages: PageActions,
    viewModel: BlockedViewModel = hiltViewModel(),
) {
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)
    BlockedLayout(
        session = viewModel.session,
        pages = pages,
        snackbarHost = { NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding()) },
    )
}
