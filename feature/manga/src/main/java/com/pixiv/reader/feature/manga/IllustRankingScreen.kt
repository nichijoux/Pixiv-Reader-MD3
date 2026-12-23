package com.pixiv.reader.feature.manga

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.ranking.ui.RANKING_GRID_MIN_COLUMN_WIDTH
import com.pixiv.reader.core.ranking.ui.RankingDateChipRow
import com.pixiv.reader.core.ranking.ui.RankingIllustSkeleton
import com.pixiv.reader.core.ranking.ui.RankingList
import com.pixiv.reader.core.ranking.ui.RankingScaffold
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState

/**
 * 插画/漫画排行榜共享页（两榜 UI 一致，仅资源与 VM 不同）：分段 Tab + 滑动切换 + 按日期回看历史榜。
 * 平板启用 Master-Detail；详情 pane 复用 core:comment [IllustDetailWithCommentsPane]。
 */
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

    RankingScaffold(
        title = title,
        onBack = onBack,
        selectedDate = currentDate,
        onSelectDate = viewModel::selectDate,
        onOpenWork = onOpenIllust,
        notifications = { NotificationHost(notificationHostState, modifier = it) },
        detailPane = { selectedId ->
            IllustDetailWithCommentsPane(
                selectedId = selectedId,
                placeholder = placeholderText,
                onOpenUser = onOpenUser,
                onOpenViewer = onOpenViewer,
                onSearchTag = onSearchTag,
            )
        },
    ) { paneEnabled, open ->
        val contentFilter = LocalContentFilter.current
        val browseItems = {
            val items = viewModel.stateFor(viewModel.currentMode).items.value
            if (contentFilter.isActive) items.filter { contentFilter.accepts(it) } else items
        }
        RankingList(
            modes = viewModel.modes,
            onModeSelect = viewModel::onPageSelected,
            stateFor = viewModel::stateFor,
            onRetry = viewModel::retry,
            onLoadMore = viewModel::loadMore,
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
                onClick = { open(item.id) },
                browseItems = browseItems.takeUnless { paneEnabled },
                onToggleFavorite = { fav -> viewModel.toggleIllustFavorite(item.id, fav) },
                onOpenAuthor = { item.user?.id?.let(onOpenUser) },
                onTagClick = onSearchTag,
            )
        }
    }
}
