package com.pixiv.reader.core.ui.component.layout

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.material3.NavigationItemColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import com.pixiv.reader.shared.design.LocalBackStack
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.common.ui.classifyWindowWidth

@Composable
actual fun currentWindowSizeClass(): WindowSizeClass =
    classifyWindowWidth(LocalConfiguration.current.screenWidthDp)

@Composable
internal actual fun workDetailOwner(): Any? = LocalViewModelStoreOwner.current?.viewModelStore

@Composable
actual fun detailPaneBackAction(selected: Any?, onBack: () -> Unit): () -> Unit {
    val stack = LocalBackStack.current
    if (stack != null) return { if (selected == null || !stack.back()) onBack() }
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    return if (selected != null && dispatcher != null) dispatcher::onBackPressed else onBack
}

// 两个 Material 3 版本的选中文字颜色参数不同。
internal actual fun railColors(icon: Color, label: Color, indicator: Color, inactive: Color) = NavigationItemColors(
    selectedIconColor = icon,
    selectedTextColorTopIconPosition = label,
    selectedTextColorStartIconPosition = label,
    selectedIndicatorColor = indicator,
    unselectedIconColor = inactive,
    unselectedTextColor = inactive,
    disabledIconColor = inactive.copy(alpha = 0.38f),
    disabledTextColor = inactive.copy(alpha = 0.38f),
)
