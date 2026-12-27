package com.pixiv.reader.shared.design

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.window.DialogProperties
import com.pixiv.reader.core.ui.theme.Sizes

// 明确是否允许半展开，保持各平台可停靠的位置一致。
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun rememberModalBottomSheetState(skipPartiallyExpanded: Boolean): SheetState =
    rememberBottomSheetState(
        initialValue = SheetValue.Hidden,
        enabledValues = if (skipPartiallyExpanded) setOf(SheetValue.Hidden, SheetValue.Expanded) else SheetValue.entries.toSet(),
    )

/** 系统使用异步返回事件，桌面的鼠标侧键也需要先关掉当前弹层。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModalBottomSheet(
    onDismissRequest: () -> Unit,
    sheetState: SheetState,
    shape: Shape,
    containerColor: Color,
    content: @Composable ColumnScope.() -> Unit,
) {
    LocalBackStack.current?.RegisterBackHandler(enabled = true, onBack = onDismissRequest)
    // 手柄外层的点击区域由 Material 创建。只替换它的反馈，正文仍沿用各控件的裁剪。
    val contentIndication = LocalIndication.current
    CompositionLocalProvider(LocalIndication provides ripple(bounded = false, radius = Sizes.s20)) {
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = onDismissRequest,
            sheetState = sheetState,
            shape = shape,
            containerColor = containerColor,
        ) {
            CompositionLocalProvider(LocalIndication provides contentIndication) { content() }
        }
    }
}

/** 确认框与底部面板使用同一返回栈，禁止侧键越过弹窗关闭底层路由。 */
@Composable
fun Dialog(
    onDismissRequest: () -> Unit,
    properties: DialogProperties,
    content: @Composable () -> Unit,
) {
    LocalBackStack.current?.RegisterBackHandler(enabled = true, onBack = onDismissRequest)
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismissRequest,
        properties = properties,
        content = content,
    )
}
