package com.pixiv.reader.feature.comic.ui

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.ComicBanner
import com.pixiv.api.model.ComicWorkSummary
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.feature.comic.state.ComicRankingMode
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.component.layout.SegmentedPager
import com.pixiv.reader.core.ui.component.list.RefreshHapticEffect
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.input.CompactFilterChip
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.comic.R
import com.pixiv.reader.feature.comic.state.ComicHomeViewModel
import com.pixiv.reader.feature.comic.state.ComicRankingState
import com.pixiv.reader.feature.comic.state.ComicTopState

private enum class ComicHomeTab(val labelRes: Int) {
    TOP(R.string.comic_tab_top),

    RANKING(R.string.comic_tab_ranking),
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun ComicHomeRoute(
    onBack: () -> Unit,
    onOpenWork: (Long) -> Unit,
    onOpenSearch: () -> Unit,
    viewModel: ComicHomeViewModel = hiltViewModel(),
) {
    val top by viewModel.top.collectAsStateWithLifecycle()
    val topRefreshing by viewModel.topRefreshing.collectAsStateWithLifecycle()
    val ranking by viewModel.ranking.collectAsStateWithLifecycle()
    val rankingRefreshing by viewModel.rankingRefreshing.collectAsStateWithLifecycle()
    val notificationHost = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHost)

    Scaffold(
        topBar = {
            BackTopAppBar(
                title = stringResource(R.string.comic_title),
                onBack = onBack,
                actions = {
                    IconButton(onClick = onOpenSearch) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = stringResource(R.string.comic_search_action),
                        )
                    }
                },
            )
        },
        snackbarHost = {
            NotificationHost(notificationHost, modifier = Modifier.navigationBarsPadding())
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding).fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                SegmentedPager(
                    tabs = ComicHomeTab.entries,
                    onSelect = {},
                    tabLabel = { it.labelRes },
                    pagerModifier = Modifier.fillMaxSize(),
                ) { _, tab ->
                    when (tab) {
                        ComicHomeTab.TOP -> ComicTopTab(
                            top = top,
                            isRefreshing = topRefreshing,
                            onRefresh = { viewModel.loadTop(isRefresh = true) },
                            onOpenWork = onOpenWork,
                            onRetry = { viewModel.loadTop(isRefresh = false) },
                        )
                        ComicHomeTab.RANKING -> ComicRankingTab(
                            ranking = ranking,
                            isRefreshing = rankingRefreshing,
                            onRefresh = viewModel::refreshRanking,
                            onOpenWork = onOpenWork,
                            onSelectMode = viewModel::selectRankingMode,
                            onSelectLabel = viewModel::selectLabel,
                            onRetry = viewModel::retry,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ComicTopTab(
    top: ComicTopState,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenWork: (Long) -> Unit,
    onRetry: () -> Unit,
) {
    // 动效方案在组合期取好：item lambda 不是组合上下文，无法在其中读取 MaterialTheme
    val motionScheme = MaterialTheme.motionScheme
    RefreshHapticEffect(isRefreshing)
    when (top) {
        LoadState.Loading -> ComicHomeSkeleton(showRankingHeader = false)
        is LoadState.Error -> ErrorBox(message = top.message, onRetry = onRetry)
        is LoadState.Content -> PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            val data = top.data
            ComicWorksGrid {
                if (data.banners.isNotEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "comic_top_banners") {
                        ComicBannerRow(banners = data.banners, onOpenWork = onOpenWork)
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "comic_top_recent_title") {
                    SectionTitle(
                        text = stringResource(R.string.comic_section_recent),
                        icon = Icons.Filled.AutoStories,
                        accent = SettingAccentOrange,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = Spacing.sm),
                    )
                }
                if (data.recentWorks.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "comic_top_empty") {
                        EmptyBox(text = stringResource(R.string.comic_empty_recent))
                    }
                }
                comicWorkItems(
                    works = data.recentWorks,
                    key = { it.id },
                    motionScheme = motionScheme,
                    onOpenWork = onOpenWork,
                )
            }
        }
    }
}

/** banner 横滑行：站内作品页链接可直达详情，其余非作品横幅降饱和展示且不可点。 */
@Composable
private fun ComicBannerRow(banners: List<ComicBanner>, onOpenWork: (Long) -> Unit) {
    val haptic = rememberHapticCue()
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        items(banners.size, key = { "${banners[it].id}:$it" }) { index ->
            val banner = banners[index]
            val workId = parseComicWorkId(banner.url)
            val interaction = remember { MutableInteractionSource() }
            PixivImage(
                url = banner.imageUrl,
                contentDescription = stringResource(R.string.comic_cd_banner),
                modifier = Modifier
                    .width(BANNER_WIDTH)
                    .aspectRatio(
                        if (banner.width > 0 && banner.height > 0) {
                            banner.width.toFloat() / banner.height
                        } else {
                            2f
                        },
                    )
                    .then(if (workId != null) Modifier.pressScale(interaction) else Modifier.alpha(0.75f))
                    .clip(AppShapes.cardLarge)
                    .then(
                        if (workId != null) {
                            Modifier.clickable(
                                interactionSource = interaction,
                                indication = LocalIndication.current,
                            ) {
                                haptic(PixivHaptics.HapticCue.SELECT)
                                onOpenWork(workId)
                            }
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun ComicRankingTab(
    ranking: ComicRankingState,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    onOpenWork: (Long) -> Unit,
    onSelectMode: (ComicRankingMode) -> Unit,
    onSelectLabel: (String) -> Unit,
    onRetry: () -> Unit,
) {
    // 动效方案在组合期取好：item lambda 不是组合上下文，无法在其中读取 MaterialTheme
    val motionScheme = MaterialTheme.motionScheme
    val loadState = ranking.loadState
    RefreshHapticEffect(isRefreshing)
    when {
        loadState is LoadState.Loading && ranking.labels.isEmpty() ->
            ComicHomeSkeleton(showRankingHeader = true)
        loadState is LoadState.Error && ranking.labels.isEmpty() -> ErrorBox(message = loadState.message, onRetry = onRetry)
        else -> PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = onRefresh,
            modifier = Modifier.fillMaxSize(),
        ) {
            ComicWorksGrid {
                item(span = { GridItemSpan(maxLineSpan) }, key = "comic_ranking_modes") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        CompactFilterChip(
                            label = stringResource(R.string.comic_ranking_mode_weekly),
                            icon = Icons.Filled.CalendarToday,
                            selected = ranking.selectedMode == ComicRankingMode.WEEKLY,
                            accent = SettingAccentOrange,
                            onClick = { onSelectMode(ComicRankingMode.WEEKLY) },
                        )
                        CompactFilterChip(
                            label = stringResource(R.string.comic_ranking_mode_popularity),
                            icon = Icons.Filled.Whatshot,
                            selected = ranking.selectedMode == ComicRankingMode.POPULARITY,
                            accent = SettingAccentPink,
                            onClick = { onSelectMode(ComicRankingMode.POPULARITY) },
                        )
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "comic_ranking_labels") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                        items(ranking.labels.size) { index ->
                            val label = ranking.labels[index]
                            CompactFilterChip(
                                label = label,
                                selected = ranking.selectedLabel == label,
                                accent = SettingAccentBlue,
                                onClick = { onSelectLabel(label) },
                            )
                        }
                    }
                }
                when (loadState) {
                    is LoadState.Loading -> item(span = { GridItemSpan(maxLineSpan) }, key = "comic_ranking_loading") {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = Spacing.xl),
                            contentAlignment = androidx.compose.ui.Alignment.Center,
                        ) {
                            LoadingIndicator()
                        }
                    }
                    is LoadState.Content -> {
                        if (loadState.data.isEmpty()) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "comic_ranking_empty") {
                                EmptyBox(text = stringResource(R.string.comic_empty_ranking))
                            }
                        }
                        // key 含模式/标签前缀：切榜即整榜换 key → 全量重新进场淡入
                        comicWorkItems(
                            works = loadState.data,
                            key = { "${ranking.selectedMode}-${ranking.selectedLabel}-${it.id}" },
                            motionScheme = motionScheme,
                            onOpenWork = onOpenWork,
                        )
                    }
                    is LoadState.Error -> item(span = { GridItemSpan(maxLineSpan) }, key = "comic_ranking_error") {
                        ErrorBox(message = loadState.message, onRetry = onRetry)
                    }
                }
            }
        }
    }
}

@Composable
private fun ComicWorksGrid(content: LazyGridScope.() -> Unit) {
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(GRID_MIN_COLUMN_WIDTH),
        state = rememberLazyGridState(),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.md,
            top = Spacing.sm,
            end = Spacing.md,
            bottom = Spacing.sm + navBarBottom,
        ),
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        verticalArrangement = Arrangement.spacedBy(Spacing.md),
        content = content,
    )
}

private fun LazyGridScope.comicWorkItems(
    works: List<ComicWorkSummary>,
    key: (ComicWorkSummary) -> Any,
    motionScheme: MotionScheme,
    onOpenWork: (Long) -> Unit,
) {
    items(works, key = key) { work ->
        ComicWorkCard(
            title = work.title.orEmpty(),
            author = work.author.orEmpty(),
            coverUrl = work.thumbnailImageUrl ?: work.mainImageUrl,
            storiesCount = work.storiesCount,
            onClick = { onOpenWork(work.id) },
            modifier = animateFeedItem(Modifier, motionScheme),
        )
    }
}

private val GRID_MIN_COLUMN_WIDTH = 112.dp

private val BANNER_WIDTH = 280.dp
