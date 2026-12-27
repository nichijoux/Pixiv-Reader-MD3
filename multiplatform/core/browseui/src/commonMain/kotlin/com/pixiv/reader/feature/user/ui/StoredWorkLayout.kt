package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.ui.component.actions.WorkCards
import com.pixiv.reader.shared.WorkEntry
import com.pixiv.reader.core.ui.component.layout.WorkPane
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.ui.component.list.FeedPage
import com.pixiv.reader.core.common.config.ContentFilterConfig
import com.pixiv.reader.core.common.model.selectState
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.Overlay
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.feature.user.state.HistoryFilter
import com.pixiv.reader.feature.user.state.StoredItems
import kotlinx.coroutines.flow.StateFlow
import com.pixiv.reader.core.ui.component.layout.TopBarClearButton
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun <T : WorkEntry, D : Any> StoredWorkLayout(
    items: StoredItems<T>,
    pane: WorkPane<D>,
    selectedId: (D) -> Long?,
    detail: @Composable (D) -> Unit,
    initialType: String = "",
    onSelect: (HistoryFilter) -> Unit = {},
    cards: WorkCards<T, *>,
    bookmarkUnknown: (Work) -> Unit,
    onPreview: (Work) -> Unit = {},
    bookTag: ((String) -> Unit)? = null,
    bookSeries: (Long) -> Unit = cards.pages::openSeries,
    feed: @Composable (HistoryFilter, StateFlow<List<T>>, Boolean) -> FeedPage<T>,
    grid: (HistoryFilter) -> LazyStaggeredGridState? = { null },
    list: (HistoryFilter) -> LazyListState? = { null },
    refresh: ((HistoryFilter) -> Unit)? = null,
    filter: ContentFilterConfig = ContentFilterConfig(),
) {
    val tabs = items.tabs
    val pager = rememberPagerState(tabs.indexOfFirst { it.targetType == initialType }.coerceAtLeast(0)) { tabs.size }
    val active = tabs[pager.currentPage]
    val page = items.page(active)
    val hasEntries by key(page) {
        remember(page) { page.selectState { it.isNotEmpty() } }.collectAsState()
    }
    var previous by remember { mutableStateOf(active) }
    val selected = pane.selected
    LaunchedEffect(page, selected) {
        if (selected == null) return@LaunchedEffect
        val id = selectedId(selected) ?: return@LaunchedEffect
        items.awaitRemoval(active, id)
        if (pane.selected === selected) pane.close()
    }
    val back = detailPaneBackAction(selected, cards.pages.back)
    val title = stringResource(if (items.later) Res.string.read_later_title else Res.string.history_title)
    Scaffold(
        topBar = {
            BackTopAppBar(title = title, onBack = back) {
                if (hasEntries) {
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
                    val current = feed(tab, items.page(tab), enabled)
                    val images = tab == HistoryFilter.ILLUST
                    WorkFeed(
                        page = current.state, key = { it.work.key },
                        images = images, novels = tab == HistoryFilter.NOVEL,
                        grid = grid(tab), list = list(tab), pinch = images && refresh != null,
                        contentType = { it.work.kind },
                        filterKey = filter, visible = if (!images || !filter.isActive) null else ({ row ->
                            val work = row.work
                            filter.acceptsWork(work.adult, work.ai)
                        }),
                        onRetry = current.retry, onLoadMore = current.more, refreshing = current.refreshing,
                        refresh = refresh?.let { reload ->
                            { if (!current.state.isLoading && !current.state.isLoadingMore) reload(tab) }
                        },
                        empty = { scroll ->
                            StoredEmpty(tab.empty(items.later), items.later, images, if (items.later) Modifier else scroll)
                        },
                    ) { row, visible, modifier ->
                        val currentRows by rememberUpdatedState(visible)
                        cards.Card(
                            row, modifier, { currentRows }, unknown = bookmarkUnknown,
                            tag = bookTag.takeIf { row.work.isNovel }, series = bookSeries,
                        ) { work ->
                            if (enabled && (work.isImage || work.isNovel)) onPreview(work)
                            pane.openWork(work, enabled, cards.pages)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StoredEmpty(label: UiStringId, later: Boolean, images: Boolean, modifier: Modifier = Modifier) {
    val title = stringResource(label)
    if (later) {
        EmptyBox(
            title, modifier, hint = stringResource(Res.string.read_later_empty_hint),
            icon = if (images) Icons.Filled.Image else Icons.AutoMirrored.Filled.MenuBook,
            accent = SettingAccentOrange,
        )
    } else EmptyBox(title, modifier)
}
