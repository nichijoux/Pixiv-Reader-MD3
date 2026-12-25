package com.pixiv.reader.feature.discover.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.ranking.ui.RANKING_GRID_MIN_COLUMN_WIDTH
import com.pixiv.reader.core.ranking.ui.RankingIllustSkeleton
import com.pixiv.reader.core.ranking.ui.RankingList
import com.pixiv.reader.core.ranking.ui.RankingScaffold
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.detail.defaultIllustDetailStrings
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.AiRankingViewModel
import com.pixiv.reader.feature.discover.state.FilteredRankingViewModel
import com.pixiv.reader.feature.discover.state.PeriodRankingViewModel
import com.pixiv.reader.feature.discover.state.WallpaperRankingViewModel

@Composable
private fun FilteredRankingScreen(
    title: String,
    filter: (Illust) -> Boolean,
    filteredEmptyText: String,
    eraChips: Boolean,
    viewModel: FilteredRankingViewModel,
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onSearchTag: (String) -> Unit,
) {
    val selectedDate by viewModel.selectedDate.collectAsStateWithLifecycle()

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    RankingScaffold(
        title = title,
        onBack = onBack,
        selectedDate = selectedDate,
        onSelectDate = viewModel::selectDate,
        onOpenWork = onOpenIllust,
        notifications = { NotificationHost(notificationHostState, modifier = it) },
        detailPane = { selectedId ->
            IllustDetailWithCommentsPane(
                selectedId = selectedId,
                placeholder = stringResource(R.string.ranking_preview_placeholder),
                onOpenUser = onOpenUser,
                onOpenViewer = onOpenViewer,
                onSearchTag = onSearchTag,
                strings = defaultIllustDetailStrings().copy(
                    expand = stringResource(R.string.ranking_detail_expand),
                ),
            )
        },
    ) { paneEnabled, open ->
        val contentFilter = LocalContentFilter.current
        val browseItems = {
            viewModel.stateFor(viewModel.currentMode).items.value.filter { filter(it) && contentFilter.accepts(it) }
        }
        RankingList(
            modes = viewModel.modes,
            onModeSelect = viewModel::onPageSelected,
            stateFor = viewModel::stateFor,
            // 日期变更时换复合键，让 RankingList 绑定对应日期的 PagedState
            stateKey = selectedDate.orEmpty(),
            onRetry = viewModel::retry,
            onLoadMore = viewModel::loadMore,
            emptyText = filteredEmptyText,
            filter = filter,
            filterKey = { mode -> viewModel.board.request(mode, selectedDate) },
            filteredEmptyText = filteredEmptyText,
            skeleton = { RankingIllustSkeleton(gridMinColumnWidth = RANKING_GRID_MIN_COLUMN_WIDTH) },
            gridMinColumnWidth = RANKING_GRID_MIN_COLUMN_WIDTH,
            listHeader = { EraHeader(selectedDate, eraChips, viewModel::selectDate) },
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

@Composable
fun AiRankingRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onSearchTag: (String) -> Unit,
    viewModel: AiRankingViewModel = hiltViewModel(),
) {
    FilteredRankingScreen(
        title = stringResource(R.string.ranking_ai_title),
        // 服务端 mode=day_ai 已完成 AI 过滤，常规榜不含 AI 作品，客户端无需再滤
        filter = { true },
        filteredEmptyText = stringResource(R.string.ranking_ai_empty),
        eraChips = false,
        viewModel = viewModel,
        onBack = onBack,
        onOpenIllust = onOpenIllust,
        onOpenUser = onOpenUser,
        onOpenViewer = onOpenViewer,
        onSearchTag = onSearchTag,
    )
}

@Composable
fun WallpaperRankingRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onSearchTag: (String) -> Unit,
    viewModel: WallpaperRankingViewModel = hiltViewModel(),
) {
    FilteredRankingScreen(
        title = stringResource(R.string.ranking_wallpaper_title),
        filter = { viewModel.board.acceptsSize(it.width, it.height) },
        filteredEmptyText = stringResource(R.string.ranking_wallpaper_empty),
        eraChips = false,
        viewModel = viewModel,
        onBack = onBack,
        onOpenIllust = onOpenIllust,
        onOpenUser = onOpenUser,
        onOpenViewer = onOpenViewer,
        onSearchTag = onSearchTag,
    )
}

@Composable
fun EraRankingRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onSearchTag: (String) -> Unit,
    viewModel: PeriodRankingViewModel = hiltViewModel(),
) {
    FilteredRankingScreen(
        title = stringResource(R.string.ranking_era_title),
        filter = { true },
        filteredEmptyText = stringResource(R.string.ranking_era_empty),
        eraChips = true,
        viewModel = viewModel,
        onBack = onBack,
        onOpenIllust = onOpenIllust,
        onOpenUser = onOpenUser,
        onOpenViewer = onOpenViewer,
        onSearchTag = onSearchTag,
    )
}
