package com.pixiv.reader.core.ui.component.feedback

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback

object PixivHaptics {
    enum class HapticCue { SELECT, TOGGLE, SUCCESS, GESTURE_START, REJECT, LONG_PRESS }
}

// 由当前 Compose 宿主决定设备是否能提供触觉反馈。
@Composable
fun rememberHapticCue(): (PixivHaptics.HapticCue) -> Unit {
    val feedback = LocalHapticFeedback.current
    return remember(feedback) {
        { cue ->
            feedback.performHapticFeedback(
                when (cue) {
                    PixivHaptics.HapticCue.LONG_PRESS -> HapticFeedbackType.LongPress
                    PixivHaptics.HapticCue.TOGGLE -> HapticFeedbackType.ToggleOn
                    PixivHaptics.HapticCue.SUCCESS -> HapticFeedbackType.Confirm
                    PixivHaptics.HapticCue.REJECT -> HapticFeedbackType.Reject
                    PixivHaptics.HapticCue.GESTURE_START -> HapticFeedbackType.GestureThresholdActivate
                    PixivHaptics.HapticCue.SELECT -> HapticFeedbackType.TextHandleMove
                },
            )
        }
    }
}
