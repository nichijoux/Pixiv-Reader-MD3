package com.pixiv.reader.feature.discover.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import com.pixiv.reader.feature.discover.state.PixivisionViewModel

@Composable
fun PixivisionRoute(
    onBack: () -> Unit,
    viewModel: PixivisionViewModel = hiltViewModel(),
) {
    val context = LocalContext.current

    PixivisionLayout(
        onBack = onBack,
        page = viewModel.paged.collectAsPagedUiState(),
        onRetry = viewModel::load,
        onLoadMore = viewModel::loadMore,
        onOpen = { url ->
            context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        },
    )
}
