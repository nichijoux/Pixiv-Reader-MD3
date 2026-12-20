package com.pixiv.reader.feature.user.ui

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.ui.component.card.CreatorProfile
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.component.layout.TopBarClearButton
import com.pixiv.reader.core.ui.component.layout.WorkDetailOverlay
import com.pixiv.reader.core.ui.component.layout.WorkDetailState
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget
import com.pixiv.reader.core.ui.component.layout.detailPaneBackAction
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.restoreIllust
import com.pixiv.reader.feature.user.data.restoreNovelCardData
import com.pixiv.reader.feature.user.state.HistoryFilter
import com.pixiv.reader.feature.user.state.HistoryViewModel
import com.pixiv.reader.feature.user.state.awaitRemovalOf
import kotlinx.coroutines.flow.StateFlow

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    detailPane: @Composable (WorkDetailTarget) -> Unit,
    viewModel: HistoryViewModel = hiltViewModel(),
) {
    val pagerState = rememberPagerState(pageCount = { HistoryFilter.entries.size })
    val activeFilter = HistoryFilter.entries[pagerState.currentPage]
    val activePage = viewModel.historyFor(activeFilter)
    val history by activePage.collectAsStateWithLifecycle()
    val detail = rememberStoredWorkDetailState(activePage, BrowseHistoryEntity::targetId)
    val context = LocalContext.current
    val notificationHostState = com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState()
    com.pixiv.reader.core.ui.component.feedback.UiMessageEffect(viewModel.message, notificationHostState)

    Scaffold(
        topBar = {
            BackTopAppBar(
                title = stringResource(R.string.history_title),
                onBack = detailPaneBackAction(detail.selected, onBack),
            ) {
                if (history.isNotEmpty()) {
                    TopBarClearButton(
                        text = stringResource(R.string.user_action_clear),
                        onClick = {
                            detail.close()
                            viewModel.clearByType(activeFilter)
                        },
                    )
                }
            }
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        WorkDetailOverlay(
            state = detail,
            onOpenIllust = onOpenIllust,
            onOpenNovel = onOpenNovel,
            detailPane = detailPane,
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
        ) { openIllust, openNovel ->
            Column(modifier = Modifier.fillMaxSize()) {
                SegmentedPager(
                    tabs = HistoryFilter.entries,
                    state = pagerState,
                    onSelect = {},
                    tabLabel = { it.labelRes },
                    pageContent = { _, tab ->
                        val pageHistory by viewModel.historyFor(tab).collectAsStateWithLifecycle()
                        when (tab) {
                            HistoryFilter.ILLUST -> IllustHistoryList(
                                entries = pageHistory,
                                viewModel = viewModel,
                                onOpenIllust = openIllust,
                                onOpenUser = onOpenUser,
                            )
                            HistoryFilter.NOVEL -> NovelHistoryList(
                                entries = pageHistory,
                                viewModel = viewModel,
                                onOpenNovel = openNovel,
                                onOpenUser = onOpenUser,
                                onOpenSeries = onOpenSeries,
                                context = context,
                            )
                            HistoryFilter.USER -> UserHistoryList(
                                entries = pageHistory,
                                viewModel = viewModel,
                                onOpenUser = onOpenUser,
                                context = context,
                            )
                        }
                    },
                )
            }
        }
    }
}

@Composable
internal fun <T> rememberStoredWorkDetailState(page: StateFlow<List<T>>, targetId: (T) -> Long): WorkDetailState {
    val detail = rememberWorkDetailState(page)
    val selected = detail.selected
    LaunchedEffect(detail, selected) {
        if (selected == null) return@LaunchedEffect
        page.awaitRemovalOf(selected.id, targetId)
        if (detail.selected == selected) detail.close()
    }
    return detail
}

@Composable
internal fun <T> UserCardLazyColumn(
    items: List<T>,
    key: (T) -> Any,
    itemContent: @Composable LazyItemScope.(item: T, modifier: Modifier) -> Unit,
) {
    val motionScheme: MotionScheme = MaterialTheme.motionScheme
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.lg,
            top = Spacing.lg,
            end = Spacing.lg,
            bottom = Spacing.lg + navBarBottom,
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        items(items, key = key) { item ->
            itemContent(item, animateFeedItem(Modifier, motionScheme))
        }
    }
}

@Composable
private fun IllustHistoryList(
    entries: List<BrowseHistoryEntity>,
    viewModel: HistoryViewModel,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
) {
    // payloadJson 解析一次并随 entries 记忆：无 remember 时父级任何重组都会触发全量解析
    val illusts = remember(entries) {
        entries.map {
            restoreIllust(it.payloadJson, it.targetId, it.title, it.coverUrl, includeAccountState = false)
        }.distinctBy { it.id }
    }
    if (illusts.isEmpty()) {
        EmptyBox(stringResource(R.string.history_empty_illust))
        return
    }
    IllustWaterfallGrid(
        illusts = illusts,
        onItemClick = onOpenIllust,
        onLoadMore = {},
        hasMore = false,
        isLoadingMore = false,
        onToggleFavorite = { id, fav -> viewModel.toggleIllustFavorite(id, fav) },
        onBookmarkUnknown = { id -> viewModel.bookmarkFromUnknown("illust", id) },
        onOpenUser = onOpenUser,
    )
}

// ── 小说：NovelCard（payloadJson 完整信息） ──────────────────────────────────

@Composable
private fun NovelHistoryList(
    entries: List<BrowseHistoryEntity>,
    viewModel: HistoryViewModel,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    context: Context,
) {
    if (entries.isEmpty()) {
        EmptyBox(stringResource(R.string.history_empty_novel))
        return
    }
    UserCardLazyColumn(items = entries, key = { it.id }) { entry, itemModifier ->
        val card = restoreNovelCardData(
            entry.payloadJson,
            fallbackId = entry.targetId,
            fallbackTitle = entry.title ?: context.getString(R.string.untitled),
            fallbackCoverUrl = entry.coverUrl,
            includeAccountState = false,
        )
        NovelCard(
            novel = card,
            onClick = { onOpenNovel(entry.targetId) },
            onOpenAuthor = { card.authorId.takeIf { it != 0L }?.let(onOpenUser) },
            onToggleFavorite = { fav -> viewModel.toggleNovelFavorite(entry.targetId, fav) },
            onBookmarkUnknown = { viewModel.bookmarkFromUnknown("novel", entry.targetId) },
            onTagClick = {},
            onSeriesClick = { card.seriesId?.let(onOpenSeries) },
            modifier = itemModifier,
        )
    }
}

// ── 用户：CreatorProfileCard ─────────────────────────────────────────────────

@Composable
private fun UserHistoryList(
    entries: List<BrowseHistoryEntity>,
    viewModel: HistoryViewModel,
    onOpenUser: (Long) -> Unit,
    context: Context,
) {
    if (entries.isEmpty()) {
        EmptyBox(stringResource(R.string.history_empty_user))
        return
    }
    UserCardLazyColumn(items = entries, key = { it.id }) { entry, itemModifier ->
        CreatorProfileCard(
            profile = entry.toCreatorProfile(context),
            onToggleFollow = { followed -> viewModel.toggleFollowUser(entry.targetId, followed) },
            onClick = { onOpenUser(entry.targetId) },
            modifier = itemModifier,
        )
    }
}

// ── 数据转换（历史快照 → 通用组件数据，插画/小说见 SnapshotRestore.kt） ──────────

private fun BrowseHistoryEntity.toCreatorProfile(context: Context): CreatorProfile = CreatorProfile(
    id = targetId,
    name = title ?: context.getString(R.string.unknown_user),
    avatarUrl = coverUrl,
)
