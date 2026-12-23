package com.pixiv.reader.feature.discover.ui

import android.content.Intent
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import com.pixiv.reader.feature.discover.state.PixivisionViewModel

@Composable
fun PixivisionRoute(
    onBack: () -> Unit,
    viewModel: PixivisionViewModel = hiltViewModel(),
) {
    val context = LocalContext.current

    val state = viewModel.paged.collectAsPagedUiState()
    PixivisionLayout(
        onBack = onBack,
        page = PagedUiState(
            state.items.map {
                ArticlePreview(it.id, it.pure_title ?: it.title, it.thumbnail, it.subcategory_label, it.publish_date, it.article_url)
            },
            state.isLoading, state.isLoadingMore, state.hasMore, state.error, state.isStale,
        ),
        onRetry = viewModel::load,
        onLoadMore = viewModel::loadMore,
        onOpen = { url ->
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, android.net.Uri.parse(url))) }
        },
    )
}
