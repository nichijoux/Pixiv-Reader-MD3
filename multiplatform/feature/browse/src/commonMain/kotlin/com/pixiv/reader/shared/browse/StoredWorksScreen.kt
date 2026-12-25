package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.ui.component.feedback.LocalNotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.feature.user.state.HistoryFilter
import com.pixiv.reader.feature.user.ui.StoredWorkLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun StoredWorksScreen(state: BrowseState) {
    val app = LocalApp.current
    val notices = LocalNotificationHostState.current
    val undo = stringResource(Res.string.action_undo)
    val later = state.initial.feed == Feed.LATER
    val tabs = remember(later) { HistoryFilter.entries.filterNot { later && it == HistoryFilter.USER } }
    val pager = rememberPagerState(tabs.indexOfFirst { it.targetType == state.query.contentType }.coerceAtLeast(0)) {
        tabs.size
    }
    fun query(tab: HistoryFilter) = state.initial.copy(contentType = tab.targetType)
    val active = query(tabs[pager.currentPage])
    StoredWorkLayout(
        title = stringResource(state.initial.feed.label()),
        onBack = detailPaneBackAction(state.selection, app.back),
        canClear = state.results(active).hasVisible,
        onClear = {
            state.selection = null
            app.runTask {
                val result = app.localActions.clearStored(active.contentType, later) {
                    val removed = app.library.clearStored(active)
                    if (removed.count == 0) null else LocalResult(removed.count, removed.restore)
                } ?: return@runTask
                val message = if (later) Res.string.read_later_cleared_count else Res.string.history_cleared_count
                notices?.show(getString(message, result.count), NotificationType.Info, undo) {
                    app.runTask { result.undo() }
                }
            }
        },
    ) { modifier ->
        ListDetailOverlay(
            selected = state.selection,
            onClose = { state.selection = null },
            modifier = modifier.fillMaxSize(),
            listContent = { width, pane ->
                AdaptiveContentBox(maxWidth = width) {
                    Column(Modifier.fillMaxSize()) {
                        SegmentedPager(
                            tabs = tabs,
                            state = pager,
                            onSelect = { state.choose(query(it)) },
                            tabLabel = { it.labelRes },
                            pagerModifier = Modifier.weight(1f),
                        ) { _, tab ->
                            val q = query(tab)
                            val empty = when (tab) {
                                HistoryFilter.ILLUST -> if (later) Res.string.read_later_empty_illust_title else Res.string.history_empty_illust
                                HistoryFilter.NOVEL -> if (later) Res.string.read_later_empty_novel_title else Res.string.history_empty_novel
                                HistoryFilter.USER -> Res.string.history_empty_user
                            }
                            FeedList(q, state.results(q), state.selection, { work ->
                                if (pane && (work.isImage || work.isNovel)) state.selection = work
                                else app.navigate(Destination.Detail(work))
                            }, Modifier.fillMaxSize(), empty = empty)
                        }
                    }
                }
            },
            detailPane = {
                state.selection?.let { selected ->
                    key(selected.key) { WorkDetail(selected, { state.selection = null }, { state.selection = it }) }
                }
            },
        )
    }
}
