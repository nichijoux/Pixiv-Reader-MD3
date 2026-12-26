package com.pixiv.reader.feature.novel.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.layout.PanePlaceholder
import com.pixiv.reader.feature.novel.state.NovelSeriesViewModel

@Composable
fun NovelSeriesPane(
    selectedId: Long?,
    placeholder: String,
    onOpenNovel: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenCover: (String) -> Unit,
    onSearchTag: (String) -> Unit,
    viewModel: NovelSeriesViewModel,
) {
    LaunchedEffect(selectedId) { selectedId?.let(viewModel::switchTo) }
    val target by viewModel.session.target.collectAsStateWithLifecycle()
    if (selectedId == null || selectedId != target) PanePlaceholder(text = placeholder)
    else NovelSeriesBody(viewModel, null, onOpenNovel, onOpenCover, onOpenUser, onSearchTag, onOpenSeries)
}
