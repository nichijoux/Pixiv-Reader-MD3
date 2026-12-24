package com.pixiv.reader.shared.design

import androidx.compose.runtime.Composable
import com.pixiv.reader.core.common.ui.useRail
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.layout.AdaptiveNavScaffold
import com.pixiv.reader.core.ui.component.layout.rememberMainNavigationItems

@Composable
fun TabletScaffold(
    selectedRoute: String,
    onSelect: (String) -> Unit,
    content: @Composable () -> Unit,
) {
    AdaptiveNavScaffold(
        rememberMainNavigationItems(), selectedRoute, onSelect,
        showBottomBar = selectedRoute != "discover_tab" || currentWindowSizeClass().useRail(),
    ) { content() }
}
