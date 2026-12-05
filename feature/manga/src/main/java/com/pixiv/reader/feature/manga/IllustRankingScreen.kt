package com.pixiv.reader.feature.manga

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.ranking.ui.RANKING_GRID_MIN_COLUMN_WIDTH
import com.pixiv.reader.core.ranking.ui.RankingDateChipRow
import com.pixiv.reader.core.ranking.ui.RankingDatePickerButton
import com.pixiv.reader.core.ranking.ui.RankingIllustSkeleton
import com.pixiv.reader.core.ranking.ui.RankingList
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.detail.IllustBrowseSessionStore
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentTitle
import com.pixiv.reader.core.ui.component.layout.ListDetailOverlay
import com.pixiv.reader.core.ui.component.layout.isDetailPaneEnabled

/**
 * 插画/漫画排行榜共享页（两榜 UI 一致，仅资源与 VM 不同）：分段 Tab + 滑动切换 + 按日期回看历史榜。
 * 平板启用 Master-Detail；详情 pane 复用 core:comment [IllustDetailWithCommentsPane]。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun IllustRankingScreen(
    title: String,
    emptyText: String,
    placeholderText: String,
    viewModel: IllustRankingViewModelBase,
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onSearchTag: (String) -> Unit = {},
) {
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)
    // null = 最新榜（驱动日历入口着色与日期 chip 行）
    val currentDate by viewModel.selectedDate.collectAsStateWithLifecycle()
    // 全屏页无 NavigationRail，不减 rail 宽；必须与 ListDetailOverlay 内部判定一致
    val paneEnabled = isDetailPaneEnabled(subtractRail = false)
    var selected by remember { mutableStateOf<Illust?>(null) }

    val rankingContent: @Composable (Modifier) -> Unit = { listModifier ->
        RankingList(
            modes = viewModel.modes,
            onModeSelect = viewModel::onPageSelected,
            stateFor = viewModel::stateFor,
            onRetry = viewModel::retry,
            onLoadMore = viewModel::loadMore,
            modifier = listModifier,
            emptyText = emptyText,
            skeleton = { RankingIllustSkeleton(gridMinColumnWidth = RANKING_GRID_MIN_COLUMN_WIDTH) },
            gridMinColumnWidth = RANKING_GRID_MIN_COLUMN_WIDTH,
            stateKey = currentDate.orEmpty(),
            listHeader = {
                currentDate?.let { date ->
                    RankingDateChipRow(
                        date = date,
                        onSelectDate = viewModel::selectDate,
                        onClear = { viewModel.selectDate(null) },
                    )
                }
            },
        ) { item, rank ->
            IllustCard(
                rank = rank,
                coverHeight = 220.dp,
                illust = item,
                onClick = {
                    if (paneEnabled) {
                        selected = item
                    } else {
                        IllustBrowseSessionStore.publish(viewModel.stateFor(viewModel.currentMode).items.value, item.id)
                        onOpenIllust(item.id)
                    }
                },
                onToggleFavorite = { fav -> viewModel.toggleIllustFavorite(item.id, fav) },
                onOpenAuthor = { item.user?.id?.let(onOpenUser) },
                onTagClick = onSearchTag,
            )
        }
    }

    Scaffold(
        snackbarHost = {
            NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding())
        },
        topBar = {
            TopAppBar(
                modifier = Modifier.heroReturnChrome(),
                title = { AdaptiveContentTitle(title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.manga_cd_back),
                        )
                    }
                },
                actions = {
                    RankingDatePickerButton(
                        selectedDate = currentDate,
                        onSelectDate = viewModel::selectDate,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        if (paneEnabled) {
            ListDetailOverlay(
                selected = selected,
                onClose = { selected = null },
                modifier = Modifier.padding(padding).consumeWindowInsets(padding),
                listContent = { listMax ->
                    // RankingList 内部还有一层 760 限宽，取较小者生效
                    AdaptiveContentBox(maxWidth = listMax) { rankingContent(Modifier) }
                },
                detailPane = {
                    IllustDetailWithCommentsPane(
                        selectedId = selected?.id,
                        placeholder = placeholderText,
                        onOpenUser = onOpenUser,
                        onOpenViewer = onOpenViewer,
                        onSearchTag = onSearchTag,
                    )
                },
            )
        } else {
            rankingContent(Modifier.padding(padding))
        }
    }
}
