package com.pixiv.reader.shared.design

import androidx.compose.runtime.Composable

@Composable
actual fun BackHandler(enabled: Boolean, onBack: () -> Unit) {
    LocalBackStack.current?.RegisterBackHandler(enabled, onBack)
}
