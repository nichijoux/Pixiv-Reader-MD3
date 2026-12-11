package com.pixiv.reader.feature.manga

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.GifBox
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Leaderboard
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.network.paging.PagedState
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.svenjacobs.reveal.RevealShape
import com.pixiv.reader.core.ranking.ui.RankingBanner
import com.pixiv.reader.core.ranking.ui.RankingBannerSkeleton
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.input.PillSelectButton
import com.pixiv.reader.core.ui.component.input.PillSelectMenuItem
import com.pixiv.reader.core.ui.component.input.PillSegmentedRow
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BottomBarPanelAction
import com.pixiv.reader.core.ui.component.layout.BottomBarPanelEffect
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.core.ui.component.layout.isDetailPaneEnabled
import com.pixiv.reader.core.ui.component.list.RefreshHapticEffect
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing

/**
 * 漫画 Tab：左上角切换漫画 / 插画 / 动图三流，各自独立分页 + 下拉刷新。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaRoute(
    reselectKey: Int = 0,
    onSearchTag: (String) -> Unit = {},
    onOpenIllust: (Long) -> Unit,
    onOpenMangaRanking: () -> Unit,
    onOpenIllustRanking: () -> Unit,
    onOpenWatchlist: () -> Unit = {},
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    viewModel: MangaViewModel = hiltViewModel(),
    onBottomPanelChange: ((BottomBarPanelAction?) -> Unit)? = null,
) {
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    BottomBarPanelEffect(onBottomPanelChange, Icons.Filled.Tune, R.string.manga_browse_actions) { enabled, dismiss ->
        Column(Modifier.padding(horizontal = Spacing.md, vertical = Spacing.sm)) {
            Text(stringResource(R.string.manga_cd_switch_type), style = MaterialTheme.typography.labelLarge)
            PillSegmentedRow(
                options = MENU_ORDER.map { it to it.labelRes() },
                selected = tab,
                optionEnabled = { enabled },
                onSelect = {
                    dismiss()
                    viewModel.selectTab(it)
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                TextButton(enabled = enabled, onClick = {
                    dismiss()
                    onOpenIllustRanking()
                }) {
                    Text(stringResource(R.string.illust_cd_ranking))
                }
                TextButton(enabled = enabled, onClick = {
                    dismiss()
                    onOpenMangaRanking()
                }) {
                    Text(stringResource(R.string.manga_cd_ranking))
                }
            }
        }
    }
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    RefreshHapticEffect(isRefreshing)
    // 平板详情 pane 的选中 id；手机端不启用恒为 null
    var selectedIllustId by rememberSaveable { mutableStateOf<Long?>(null) }
    // pane 启用判定（点击分流用；回调 lambda 非 composable 上下文，需在此捕获）
    val detailPaneEnabled = isDetailPaneEnabled()

    Scaffold(
        topBar = {
            TopAppBar(
                modifier = Modifier.heroReturnChrome(),
                title = {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(Modifier.widthIn(max = MAX_CONTENT_WIDTH_DP.dp)) {
                            var menuExpanded by remember { mutableStateOf(false) }
                            PillSelectButton(
                                label = stringResource(tab.labelRes()),
                                leadingIcon = tab.icon(),
                                expanded = menuExpanded,
                                onExpandedChange = { menuExpanded = it },
                                modifier = Modifier.appTourTarget(
                                    target = AppTourTarget.MANGA_TYPE_SWITCHER,
                                    shape = RevealShape.RoundRect(20.dp),
                                    padding = PaddingValues(4.dp),
                                ),
                                accent = SettingAccentViolet,
                                contentDescription = stringResource(R.string.manga_cd_switch_type),
                            ) { dismiss ->
                                // 菜单固定按「插画 / 漫画 / 动图」展示（与默认选中的内容类型无关）
                                MENU_ORDER.forEach { type ->
                                    PillSelectMenuItem(
                                        text = stringResource(type.labelRes()),
                                        leadingIcon = type.icon(),
                                        selected = tab == type,
                                        accent = SettingAccentViolet,
                                        onClick = {
                                            viewModel.selectTab(type)
                                            dismiss()
                                        },
                                    )
                                }
                            }
                        }
                    }
                },
                actions = {
                    // 顶部奖杯入口跳对应榜单（动图段无榜单页）
                    when (tab) {
                        MangaContentType.MANGA -> Row(
                            modifier = Modifier.appTourTarget(
                                target = AppTourTarget.MANGA_RANKING,
                                shape = RevealShape.RoundRect(16.dp),
                                padding = PaddingValues(4.dp),
                            ),
                        ) {
                            IconButton(onClick = onOpenWatchlist) {
                                Icon(
                                    Icons.Filled.NotificationsActive,
                                    contentDescription = stringResource(R.string.manga_cd_watchlist),
                                )
                            }
                            IconButton(onClick = onOpenMangaRanking) {
                                Icon(
                                    Icons.Filled.Leaderboard,
                                    contentDescription = stringResource(R.string.manga_cd_ranking),
                                )
                            }
                        }
                        MangaContentType.ILLUST -> IconButton(
                            onClick = onOpenIllustRanking,
                            modifier = Modifier.appTourTarget(
                                target = AppTourTarget.MANGA_RANKING,
                                shape = RevealShape.Circle,
                                padding = PaddingValues(4.dp),
                            ),
                        ) {
                            Icon(
                                Icons.Filled.Leaderboard,
                                contentDescription = stringResource(R.string.illust_cd_ranking),
                            )
                        }
                        MangaContentType.UGOIRA -> Unit
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        modifier = Modifier.fillMaxSize(),
        // Scaffold 不垫高内容（平板导航栏区域留给列表/详情直通）；手机底部导航栏由壳层 bottomBar 承担
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        ListDetailOverlay(
            selected = selectedIllustId,
            onClose = { selectedIllustId = null },
            // 消费已应用的 padding，pane 内 navigationBarsPadding/imePadding 按剩余可见 inset 自适应
            modifier = Modifier.padding(padding).consumeWindowInsets(padding),
            listContent = { listMax ->
                // 限宽跟随 pane 状态（未选中 760 / 选中让位）
                AdaptiveContentBox(maxWidth = listMax) {
                    PullToRefreshBox(
                        isRefreshing = isRefreshing,
                        onRefresh = viewModel::pullRefresh,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        val paged = when (tab) {
                            MangaContentType.MANGA -> viewModel.recommendPaged
                            MangaContentType.ILLUST -> viewModel.illustPaged
                            MangaContentType.UGOIRA -> viewModel.ugoiraPaged
                        }
                        val emptyTextRes = when (tab) {
                            MangaContentType.MANGA -> R.string.manga_empty
                            MangaContentType.ILLUST -> R.string.manga_illust_empty
                            MangaContentType.UGOIRA -> R.string.manga_ugoira_empty
                        }
                        val banner: (@Composable () -> Unit)? = when (tab) {
                            MangaContentType.MANGA -> {
                                {
                                    RankingBanner(
                                        title = stringResource(R.string.manga_ranking_banner),
                                        desc = stringResource(R.string.manga_ranking_banner_desc),
                                        onClick = onOpenMangaRanking,
                                    )
                                }
                            }
                            MangaContentType.ILLUST -> {
                                {
                                    RankingBanner(
                                        title = stringResource(R.string.illust_ranking_banner),
                                        desc = stringResource(R.string.illust_ranking_banner_desc),
                                        onClick = onOpenIllustRanking,
                                    )
                                }
                            }
                            MangaContentType.UGOIRA -> null
                        }
                        // 按内容类型隔离组合状态，避免切换漫画/插画/动图时复用同一瀑布流滚动位置与预取计数。
                        key(tab) {
                            MangaContentList(
                                paged = paged,
                                isRefreshing = isRefreshing,
                                emptyText = stringResource(emptyTextRes),
                                rankingBanner = banner,
                                ugoiraLoader = if (tab == MangaContentType.UGOIRA) viewModel.ugoiraLoader else null,
                                onLoadMore = viewModel::loadMore,
                                onRetry = viewModel::retry,
                                // 平板（pane 启用）→ 选中进右栏详情；手机 → 全屏路由跳转
                                onOpenIllust = { id ->
                                    if (detailPaneEnabled) selectedIllustId = id else onOpenIllust(id)
                                },
                                onOpenUser = onOpenUser,
                                onToggleFavorite = { id, fav -> viewModel.toggleIllustFavorite(id, fav) },
                                onTagClick = onSearchTag,
                                scrollToTopKey = reselectKey,
                            )
                        }
                    }
                }
            },
            detailPane = {
                IllustDetailWithCommentsPane(
                    selectedId = selectedIllustId,
                    placeholder = stringResource(R.string.manga_ranking_preview_placeholder),
                    onOpenUser = onOpenUser,
                    onOpenViewer = onOpenViewer,
                )
            },
        )
    }
}

/**
 * 菜单展示顺序与枚举声明顺序排耦：改菜单顺序不影响 `MangaContentType` 的既有语义。
 */
private val MENU_ORDER = listOf(
    MangaContentType.ILLUST,
    MangaContentType.MANGA,
    MangaContentType.UGOIRA,
)

@StringRes
private fun MangaContentType.labelRes(): Int = when (this) {
    MangaContentType.MANGA -> R.string.manga_content_manga
    MangaContentType.ILLUST -> R.string.manga_content_illust
    MangaContentType.UGOIRA -> R.string.manga_content_ugoira
}

private fun MangaContentType.icon(): ImageVector = when (this) {
    MangaContentType.MANGA -> Icons.Filled.Collections
    MangaContentType.ILLUST -> Icons.Filled.Image
    MangaContentType.UGOIRA -> Icons.Filled.GifBox
}

/**
 * 按 [PagedState] 三态渲染（骨架 / 错误 / 空 / 网格）。
 */
@Composable
private fun MangaContentList(
    paged: PagedState<Illust>,
    isRefreshing: Boolean,
    emptyText: String,
    rankingBanner: (@Composable () -> Unit)?,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onToggleFavorite: (Long, Boolean) -> Unit,
    ugoiraLoader: UgoiraLoader? = null,
    onTagClick: ((String) -> Unit)? = null,
    scrollToTopKey: Int = 0,
) {
    val state = paged.collectAsPagedUiState()

    when {
        // reset 后 items 清空也走骨架；banner 骨架与真实网格 header 对齐，不随数据消失
        (state.isLoading || isRefreshing) && state.items.isEmpty() -> IllustWaterfallSkeleton(
            header = { if (rankingBanner != null) RankingBannerSkeleton() },
        )
        state.error != null && state.items.isEmpty() -> ErrorBox(
            message = state.error,
            onRetry = onRetry,
            modifier = Modifier.verticalScroll(rememberScrollState()),
        )
        state.items.isEmpty() -> Box(
            modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = emptyText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(32.dp),
            )
        }
        else -> IllustWaterfallGrid(
            illusts = state.items,
            onItemClick = onOpenIllust,
            onLoadMore = onLoadMore,
            hasMore = state.hasMore,
            isLoadingMore = state.isLoadingMore,
            onToggleFavorite = onToggleFavorite,
            onOpenUser = onOpenUser,
            ugoiraLoader = ugoiraLoader,
            header = rankingBanner,
            onTagClick = onTagClick,
            scrollToTopKey = scrollToTopKey,
        )
    }
}

