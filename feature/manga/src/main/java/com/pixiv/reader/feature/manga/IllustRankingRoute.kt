package com.pixiv.reader.feature.manga

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

@Composable
fun IllustRankingRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onSearchTag: (String) -> Unit = {},
    viewModel: IllustRankingViewModel = hiltViewModel(),
) {
    IllustRankingScreen(
        title = stringResource(R.string.illust_ranking_title),
        emptyText = stringResource(R.string.artwork_ranking_empty),
        placeholderText = stringResource(R.string.manga_ranking_preview_placeholder),
        viewModel = viewModel,
        onBack = onBack,
        onOpenIllust = onOpenIllust,
        onOpenUser = onOpenUser,
        onOpenViewer = onOpenViewer,
        onSearchTag = onSearchTag,
    )
}
