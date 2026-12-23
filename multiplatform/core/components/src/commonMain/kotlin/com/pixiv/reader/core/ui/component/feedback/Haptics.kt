package com.pixiv.reader.core.ui.component.feedback

import androidx.compose.runtime.Composable

object PixivHaptics {
    enum class HapticCue { SELECT, TOGGLE, SUCCESS, GESTURE_START, REJECT, LONG_PRESS }
}

@Composable
expect fun rememberHapticCue(): (PixivHaptics.HapticCue) -> Unit
