package com.pixiv.reader.feature.discover.ui

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.ui.component.list.feedPage
import com.pixiv.reader.feature.discover.state.PixivisionViewModel

@Composable
fun PixivisionRoute(
    onBack: () -> Unit,
    viewModel: PixivisionViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val page = viewModel.articles.feedPage(viewModel.viewModelScope)

    PixivisionLayout(
        onBack = onBack,
        page = page.state,
        onRetry = page.retry,
        onLoadMore = page.more,
        onOpen = { url ->
            context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url)))
        },
    )
}
