package com.pixiv.reader.core.ui.component.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.state.PagedState

@Composable
fun <T> PagedState<T>.collectAsPagedUiState(current: Boolean = true): PagedUiState<T> {
    val items by items.collectAsStateWithLifecycle()
    val hasPage by hasPage.collectAsStateWithLifecycle()
    val isLoading by isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by isLoadingMore.collectAsStateWithLifecycle()
    val hasMore by hasMore.collectAsStateWithLifecycle()
    val error by error.collectAsStateWithLifecycle()
    val isStale by isStale.collectAsStateWithLifecycle()
    return projectPage(items, hasPage && !isLoading, isLoadingMore, hasMore, error, current, isStale)
}

@Composable
fun <T> PagedFeed(
    paged: PagedState<T>,
    emptyText: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    emptyHint: String? = null,
    emptyActionLabel: String? = null,
    onEmptyAction: (() -> Unit)? = null,
    loadingContent: @Composable () -> Unit = { LoadingBox() },
    content: @Composable (state: PagedUiState<T>) -> Unit,
) {
    PagedFeedLayout(
        paged.collectAsPagedUiState(), emptyText, onRetry, modifier, emptyHint, emptyActionLabel,
        onEmptyAction, loadingContent, content,
    )
}
