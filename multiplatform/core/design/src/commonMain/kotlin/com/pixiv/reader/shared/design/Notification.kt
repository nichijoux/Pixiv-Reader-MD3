package com.pixiv.reader.shared.design

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationStack

/** 右上角可堆叠通知宿主；若 [state] 与上级 [LocalNotificationHostState] 为同一实例则零占位退让。 */
@Composable
fun NotificationHost(
    state: NotificationHostState,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
) {
    if (LocalNotificationHostState.current === state) return

    val activeItems by state.items.collectAsState()
    NotificationStack(state, modifier, contentModifier, activeItems)
}
