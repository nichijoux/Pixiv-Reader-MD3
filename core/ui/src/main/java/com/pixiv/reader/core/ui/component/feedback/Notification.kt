package com.pixiv.reader.core.ui.component.feedback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/** 右上角可堆叠通知宿主；若 [state] 与上级 [LocalNotificationHostState] 为同一实例则零占位退让。 */
@Composable
fun NotificationHost(
    state: NotificationHostState,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
) {
    if (LocalNotificationHostState.current === state) return

    val activeItems by state.items.collectAsStateWithLifecycle()
    NotificationStack(state, modifier, contentModifier, activeItems)
}

fun com.pixiv.reader.core.common.MessageType.toNotificationType(): NotificationType = when (this) {
    com.pixiv.reader.core.common.MessageType.INFO -> NotificationType.Info
    com.pixiv.reader.core.common.MessageType.SUCCESS -> NotificationType.Success
    com.pixiv.reader.core.common.MessageType.ERROR -> NotificationType.Error
}
