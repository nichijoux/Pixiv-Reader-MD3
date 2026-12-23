package com.pixiv.reader.core.ui.component.layout

import androidx.compose.material3.NavigationItemColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import com.pixiv.reader.core.common.ui.classifyWindowWidth
import com.pixiv.reader.shared.design.LocalBackStack

@Composable
actual fun currentWindowSizeClass() = classifyWindowWidth(
    (LocalWindowInfo.current.containerSize.width / LocalDensity.current.density).toInt(),
)

@Composable
internal actual fun workDetailOwner(): Any? = LocalBackStack.current

@Composable
actual fun detailPaneBackAction(selected: Any?, onBack: () -> Unit): () -> Unit {
    val stack = LocalBackStack.current
    return { if (selected == null || stack?.back() != true) onBack() }
}

// 两个 Material 3 版本的选中文字颜色参数不同。
internal actual fun railColors(icon: Color, label: Color, indicator: Color, inactive: Color) = NavigationItemColors(
    selectedIconColor = icon,
    selectedTextColor = label,
    selectedIndicatorColor = indicator,
    unselectedIconColor = inactive,
    unselectedTextColor = inactive,
    disabledIconColor = inactive.copy(alpha = 0.38f),
    disabledTextColor = inactive.copy(alpha = 0.38f),
)
