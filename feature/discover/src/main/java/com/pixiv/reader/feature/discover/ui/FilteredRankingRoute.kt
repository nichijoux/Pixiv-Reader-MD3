package com.pixiv.reader.feature.discover.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.ranking.ui.ArtworkRankingScreen
import com.pixiv.reader.core.ui.component.detail.defaultIllustDetailStrings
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
    ArtworkRankingScreen(
        title, filteredEmptyText, viewModel, onBack, onOpenIllust, onOpenUser, onSearchTag, filter,
        listHeader = { EraHeader(it, eraChips, viewModel::selectDate) },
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
    )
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
