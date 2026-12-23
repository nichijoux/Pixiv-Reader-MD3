package com.pixiv.reader.core.ui.component.layout

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.annotation.StringRes
import androidx.compose.material3.NavigationItemColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.common.ui.classifyWindowWidth

@Composable
fun currentWindowSizeClass(): WindowSizeClass =
    classifyWindowWidth(LocalConfiguration.current.screenWidthDp)

/** 顶栏返回和系统返回共用子层级（评论 → 作品 → 列表），未选中时仍由页面导航。 */
@Composable
fun detailPaneBackAction(selected: Any?, onBack: () -> Unit): () -> Unit {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    return if (selected != null && dispatcher != null) dispatcher::onBackPressed else onBack
}

data class BottomBarPanelAction(
    val icon: ImageVector,
    @StringRes val labelRes: Int,
    val enabled: Boolean = true,
    val content: @Composable (enabled: Boolean, dismiss: () -> Unit) -> Unit,
)

// 两个 Material 3 版本的选中文字颜色参数不同。
internal fun railColors(icon: Color, label: Color, indicator: Color, inactive: Color) = NavigationItemColors(
    selectedIconColor = icon,
    selectedTextColorTopIconPosition = label,
    selectedTextColorStartIconPosition = label,
    selectedIndicatorColor = indicator,
    unselectedIconColor = inactive,
    unselectedTextColor = inactive,
    disabledIconColor = inactive.copy(alpha = 0.38f),
    disabledTextColor = inactive.copy(alpha = 0.38f),
)
