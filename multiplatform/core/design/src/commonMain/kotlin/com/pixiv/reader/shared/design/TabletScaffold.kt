package com.pixiv.reader.shared.design

import androidx.compose.runtime.*
import com.pixiv.reader.core.common.ui.useRail
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.layout.AdaptiveNavScaffold
import com.pixiv.reader.core.ui.component.layout.mainNavigationItems
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun TabletScaffold(
    selectedRoute: String,
    onSelect: (String) -> Unit,
    content: @Composable () -> Unit,
) {
    val items = mainNavigationItems(
        stringResource(Res.string.main_tab_home),
        stringResource(Res.string.main_tab_manga),
        stringResource(Res.string.main_tab_novel),
        stringResource(Res.string.main_tab_follow),
        stringResource(Res.string.main_tab_me),
    )
    AdaptiveNavScaffold(
        items, selectedRoute, onSelect,
        showBottomBar = selectedRoute != "discover_tab" || currentWindowSizeClass().useRail(),
    ) { content() }
}
