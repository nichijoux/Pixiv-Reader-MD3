package com.pixiv.reader.core.ui.component.feedback

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun NotificationHost(
    state: NotificationHostState,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
) {
    NotificationStack(state, modifier, contentModifier) { state.items.collectAsStateWithLifecycle().value }
}
