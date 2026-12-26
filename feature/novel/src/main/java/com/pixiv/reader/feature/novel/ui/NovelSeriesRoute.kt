package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.shared.PageActions
import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.feature.novel.state.NovelSeriesViewModel

@Composable
fun NovelSeriesRoute(
    pages: PageActions,
    onOpenCover: (String) -> Unit,
    viewModel: NovelSeriesViewModel = hiltViewModel(),
) {
    NovelSeriesBody(viewModel, pages, pages.back, onOpenCover)
}
