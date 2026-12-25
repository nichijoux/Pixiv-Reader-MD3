package com.pixiv.reader.core.ui.component.list

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.FeedPhase
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.feedback.feedPhase

data class PagedUiState<T>(
    val items: List<T>,
    val isLoading: Boolean,
    val isLoadingMore: Boolean,
    val hasMore: Boolean,
    val error: String?,
    val isStale: Boolean = false,
) {
    val hasContent get() = items.isNotEmpty() || hasMore && !isLoading
    val phase get() = feedPhase(isLoading, hasContent, error != null)
}

/** 首载前的占位游标不能触发预取。整页滤空仍保留真实游标，供用户继续。 */
fun <T> projectPage(
    items: List<T>,
    loaded: Boolean,
    loadingMore: Boolean,
    hasMore: Boolean,
    error: String?,
    current: Boolean = true,
    stale: Boolean = false,
) = PagedUiState(
    items = items,
    isLoading = !loaded && error == null,
    isLoadingMore = current && loaded && loadingMore,
    hasMore = current && loaded && hasMore,
    error = error,
    isStale = stale,
)

@Composable
fun <T> PagedFeedLayout(
    state: PagedUiState<T>,
    emptyText: String,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    emptyHint: String? = null,
    emptyActionLabel: String? = null,
    onEmptyAction: (() -> Unit)? = null,
    loadingContent: @Composable () -> Unit = { LoadingBox() },
    content: @Composable (state: PagedUiState<T>) -> Unit,
) {
    when (state.phase) {
        FeedPhase.LOADING -> Box(modifier) { loadingContent() }
        FeedPhase.ERROR -> Box(modifier) { ErrorBox(message = state.error, onRetry = onRetry) }
        FeedPhase.EMPTY -> Box(modifier) {
            EmptyBox(
                text = emptyText,
                hint = emptyHint,
                actionLabel = emptyActionLabel,
                onAction = onEmptyAction,
            )
        }
        FeedPhase.CONTENT -> Box(modifier) {
            content(state)
            if (state.isStale && state.isLoading) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter),
                )
            }
        }
    }
}
