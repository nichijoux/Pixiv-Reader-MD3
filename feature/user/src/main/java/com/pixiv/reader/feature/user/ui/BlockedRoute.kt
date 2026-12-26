package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.user.state.BlockedViewModel

@Composable
fun BlockedRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit = {},
    onOpenIllust: (Long) -> Unit = {},
    onOpenNovel: (Long) -> Unit = {},
    viewModel: BlockedViewModel = hiltViewModel(),
) {
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)
    BlockedLayout(
        session = viewModel.session,
        local = viewModel.localFilters.collectAsStateWithLifecycle().value,
        filterSpamComments = viewModel.spamFilter.collectAsStateWithLifecycle().value,
        onBack = onBack, onOpenUser = onOpenUser, onOpenIllust = onOpenIllust, onOpenNovel = onOpenNovel,
        snackbarHost = { NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding()) },
    )
}
