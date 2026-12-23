package com.pixiv.reader.shared.design

import androidx.activity.compose.BackHandler as AndroidBackHandler
import androidx.compose.runtime.Composable

@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) {
    val stack = LocalBackStack.current
    if (stack == null) AndroidBackHandler(enabled, onBack)
    else stack.RegisterBackHandler(enabled, onBack)
}
