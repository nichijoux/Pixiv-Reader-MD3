package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Image
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.Overlay
import com.pixiv.reader.core.ui.component.layout.PaneSelection
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.feature.user.state.HistoryFilter
import com.pixiv.reader.feature.user.state.StoredItems
import com.pixiv.reader.feature.user.state.awaitRemovalOf
import kotlinx.coroutines.flow.StateFlow
import com.pixiv.reader.core.ui.component.layout.TopBarClearButton
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun <T, D : Any> StoredWorkLayout(
    items: StoredItems<T>,
    pane: PaneSelection<D>,
    selectedId: (D) -> Long?,
    onBack: () -> Unit,
    detail: @Composable (D) -> Unit,
    initialType: String = "",
    onSelect: (HistoryFilter) -> Unit = {},
    content: @Composable (HistoryFilter, StateFlow<List<T>>, paneEnabled: Boolean) -> Unit,
) {
    val tabs = items.tabs
    val pager = rememberPagerState(tabs.indexOfFirst { it.targetType == initialType }.coerceAtLeast(0)) { tabs.size }
    val active = tabs[pager.currentPage]
    val page = items.page(active)
    val entries by key(page) { page.collectAsState() }
    var previous by remember { mutableStateOf(active) }
    val selected = pane.selected
    LaunchedEffect(page, selected) {
        if (selected == null) return@LaunchedEffect
        val id = selectedId(selected) ?: return@LaunchedEffect
        page.awaitRemovalOf(id, items.id)
        if (pane.selected === selected) pane.close()
    }
    val back = detailPaneBackAction(selected, onBack)
    val title = stringResource(if (items.later) Res.string.read_later_title else Res.string.history_title)
    Scaffold(
        topBar = {
            BackTopAppBar(title = title, onBack = back) {
                if (entries.isNotEmpty()) {
                    TopBarClearButton(
                        text = stringResource(Res.string.user_action_clear),
                        onClick = {
                            pane.close()
                            items.clear(active)
                        },
                    )
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        pane.Overlay(Modifier.padding(padding).consumeWindowInsets(padding), detail) { enabled ->
            Column(Modifier.fillMaxSize()) {
                SegmentedPager(
                    tabs = tabs,
                    state = pager,
                    onSelect = { tab ->
                        if (previous != tab) pane.close()
                        previous = tab
                        onSelect(tab)
                    },
                    tabLabel = { it.labelRes },
                    pagerModifier = Modifier.weight(1f),
                ) { _, tab ->
                    content(tab, items.page(tab), enabled)
                }
            }
        }
    }
}

@Composable
fun StoredEmpty(label: UiStringId, later: Boolean, images: Boolean, modifier: Modifier = Modifier) {
    val title = stringResource(label)
    if (later) {
        EmptyBox(
            title, modifier, hint = stringResource(Res.string.read_later_empty_hint),
            icon = if (images) Icons.Filled.Image else Icons.AutoMirrored.Filled.MenuBook,
            accent = SettingAccentOrange,
        )
    } else EmptyBox(title, modifier)
}
