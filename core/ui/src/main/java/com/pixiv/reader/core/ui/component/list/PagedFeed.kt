package com.pixiv.reader.core.ui.component.list

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.state.PagedState

@Composable
fun <T> PagedState<T>.collectAsPagedUiState(current: Boolean = true): PagedUiState<T> {
    val page by state.collectAsStateWithLifecycle()
    return page.asPage(current)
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
