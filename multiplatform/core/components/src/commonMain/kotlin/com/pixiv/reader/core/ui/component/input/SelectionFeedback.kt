package com.pixiv.reader.core.ui.component.input

import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.theme.AppShapes

// 桌面鼠标点击也会取得焦点。只观察输入方式，不消费点击和拖动。
internal fun Modifier.selectionInput(onKeyboard: (Boolean) -> Unit) = this
    .onPreviewKeyEvent {
        onKeyboard(true)
        false
    }
    .pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            onKeyboard(false)
        }
    }

/** 已有选中底色或指示器的选项只显示键盘焦点框，不叠加鼠标状态层。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SelectionFeedback(shape: Shape = AppShapes.pill, content: @Composable (Modifier) -> Unit) {
    var focused by remember { mutableStateOf(false) }
    var keyboard by remember { mutableStateOf(true) }
    val input = Modifier
        .pointerHoverIcon(PointerIcon.Hand)
        .selectionInput { keyboard = it }
        .onFocusChanged {
            focused = it.isFocused
            if (!it.hasFocus) keyboard = true
        }
    CompositionLocalProvider(LocalRippleConfiguration provides null) {
        content(if (focused && keyboard) input.border(2.dp, MaterialTheme.colorScheme.primary, shape) else input)
    }
}
