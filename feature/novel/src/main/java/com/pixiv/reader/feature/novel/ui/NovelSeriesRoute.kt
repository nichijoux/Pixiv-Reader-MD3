package com.pixiv.reader.feature.novel.ui

import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.feature.novel.state.NovelSeriesViewModel

@Composable
fun NovelSeriesRoute(
    onBack: () -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenCover: (String) -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenSeries: (Long) -> Unit,
    viewModel: NovelSeriesViewModel = hiltViewModel(),
) {
    NovelSeriesBody(viewModel, onBack, onOpenNovel, onOpenCover, onOpenUser, onSearchTag, onOpenSeries)
}
