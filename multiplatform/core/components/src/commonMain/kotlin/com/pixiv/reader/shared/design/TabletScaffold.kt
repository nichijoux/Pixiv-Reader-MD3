package com.pixiv.reader.shared.design

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import com.pixiv.reader.shared.MainTab
import com.pixiv.reader.core.common.ui.useRail
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.layout.AdaptiveNavScaffold
import com.pixiv.reader.core.ui.component.layout.rememberMainNavigationItems

@Composable
fun TabletScaffold(
    selectedRoute: String,
    onSelect: (String) -> Unit,
    keepBottomBarVisible: Boolean = false,
    content: @Composable (PaddingValues) -> Unit,
) {
    AdaptiveNavScaffold(
        rememberMainNavigationItems(), selectedRoute, onSelect,
        showBottomBar = selectedRoute != MainTab.DISCOVER || currentWindowSizeClass().useRail(),
        keepBottomBarVisible = keepBottomBarVisible,
        content = content,
    )
}
