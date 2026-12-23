package com.pixiv.reader.core.ui.component.layout

import androidx.compose.material3.NavigationItemColors
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.ui.UiStringId

@Composable
expect fun currentWindowSizeClass(): WindowSizeClass

/** 顶栏返回和系统返回共用子层级，未选中时仍由页面导航。 */
@Composable
expect fun detailPaneBackAction(selected: Any?, onBack: () -> Unit): () -> Unit

data class BottomBarPanelAction(
    val icon: ImageVector,
    val labelRes: UiStringId,
    val enabled: Boolean = true,
    val content: @Composable (enabled: Boolean, dismiss: () -> Unit) -> Unit,
)

internal expect fun railColors(icon: Color, label: Color, indicator: Color, inactive: Color): NavigationItemColors
