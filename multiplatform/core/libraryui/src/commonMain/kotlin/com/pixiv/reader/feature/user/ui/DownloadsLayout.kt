package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.feature.user.state.DownloadFilter
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsLayout(
    formats: Map<DownloadFilter, List<String>>,
    onBack: () -> Unit,
    snackbarHost: @Composable () -> Unit = {},
    banner: @Composable () -> Unit = {},
    links: @Composable (DownloadListFilter, Boolean) -> Unit = { _, _ -> },
    content: @Composable (DownloadFilter, DownloadListFilter, () -> Unit) -> Unit,
) {
    var queueFilter by rememberSaveable { mutableStateOf(DownloadQueueFilter.ALL) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var searchDialogOpen by rememberSaveable { mutableStateOf(false) }
    var selectedFormat by rememberSaveable { mutableStateOf<String?>(null) }
    val pagerState = rememberPagerState(pageCount = { DownloadFilter.entries.size })
    val currentTab = DownloadFilter.entries[pagerState.currentPage]
    val activeFormats = formats[currentTab].orEmpty()
    val effectiveSelectedFormat = selectedFormat?.takeIf { it in activeFormats }
    val searchAccent = resolveAccent(SettingAccentBlue)

    val activeFilter = DownloadListFilter(queueFilter, searchQuery.trim(), effectiveSelectedFormat)

    Scaffold(
        snackbarHost = snackbarHost,
        topBar = {
            BackTopAppBar(
                title = stringResource(Res.string.downloads_title),
                onBack = onBack,
                actions = {
                    if (currentTab == DownloadFilter.ILLUST) {
                        // 列表在确认期间变空只隐藏入口，已打开的导出继续使用原快照。
                        links(activeFilter, activeFormats.isNotEmpty())
                    }
                    IconButton(onClick = { searchDialogOpen = true }) {
                        Icon(
                            imageVector = Icons.Filled.Search,
                            contentDescription = stringResource(Res.string.downloads_search_title),
                            tint = if (searchQuery.isNotBlank()) searchAccent else LocalContentColor.current,
                        )
                    }
                    DownloadFilterSelect(
                        selectedQueue = queueFilter,
                        onSelectQueue = { queueFilter = it },
                        formats = activeFormats,
                        selectedFormat = effectiveSelectedFormat,
                        onSelectFormat = { selectedFormat = it },
                        onReset = {
                            queueFilter = DownloadQueueFilter.ALL
                            selectedFormat = null
                        },
                        modifier = Modifier.padding(end = Spacing.sm),
                    )
                },
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            Column(modifier = Modifier.fillMaxSize()) {
                banner()
                SegmentedPager(
                    tabs = DownloadFilter.entries,
                    onSelect = {},
                    tabLabel = { it.labelRes },
                    state = pagerState,
                    pagerModifier = Modifier.weight(1f),
                    between = {
                        if (searchQuery.isNotBlank()) {
                            ActiveDownloadSearchBar(
                                query = searchQuery,
                                onEdit = { searchDialogOpen = true },
                                onClear = { searchQuery = "" },
                            )
                        }
                    },
                    pageContent = { _, tab ->
                        val tabFormats = formats[tab] ?: return@SegmentedPager LoadingBox()
                        val filter = activeFilter.copy(format = selectedFormat?.takeIf { it in tabFormats })
                        content(tab, filter) {
                            queueFilter = DownloadQueueFilter.ALL
                            searchQuery = ""
                            selectedFormat = null
                        }
                    },
                )
            }
        }
    }

    if (searchDialogOpen) {
        DownloadSearchDialog(
            initialQuery = searchQuery,
            onApply = { query ->
                searchQuery = query.trim()
                searchDialogOpen = false
            },
            onClear = {
                searchQuery = ""
                searchDialogOpen = false
            },
            onDismiss = { searchDialogOpen = false },
        )
    }
}

@Composable
fun FilteredDownloadsEmpty(onReset: () -> Unit) {
    EmptyBox(
        text = stringResource(Res.string.downloads_filter_empty),
        actionLabel = stringResource(Res.string.downloads_filter_reset),
        onAction = onReset,
    )
}
