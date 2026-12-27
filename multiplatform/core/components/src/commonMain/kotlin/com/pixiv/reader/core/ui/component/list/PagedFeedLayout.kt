package com.pixiv.reader.core.ui.component.list

import com.pixiv.reader.core.common.model.ChannelFeeds
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.rememberCoroutineScope
import com.pixiv.reader.core.common.model.FeedChannel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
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

fun <T> PageSnapshot<T>.asPage(
    current: Boolean = true,
    errorLabel: String? = null,
    content: List<T> = items,
) = projectPage(
    content, hasPage && !loading, appending, hasMore, error?.let { errorLabel ?: it }, current, stale,
)

class FeedPage<T>(
    val state: PagedUiState<T>,
    val retry: () -> Unit,
    val more: () -> Unit,
    val refreshing: Boolean = false,
)

@Composable
fun <T> FeedChannel<T>.feedPage(
    scope: CoroutineScope = rememberCoroutineScope(),
    current: Boolean = true,
    errorLabel: String? = null,
    revision: Any? = null,
    refresh: () -> Boolean = { false },
): FeedPage<T> = key(this) {
    val page by state.collectAsState()
    val pulling by refreshing.collectAsState()
    LaunchedEffect(current, revision) {
        if (current) request(scope, refresh())
    }
    FeedPage(page.asPage(current, errorLabel), { request(scope, refresh = true) }, { scope.launch { pages.more() } }, pulling)
}

@Composable
fun <K : Any, T> ChannelFeeds<K, T>.channelPage(
    tab: K,
    current: Boolean = true,
    errorLabel: String? = null,
    observe: @Composable (StateFlow<PageSnapshot<T>>) -> PageSnapshot<T> = { it.collectAsState().value },
): FeedPage<T> {
    val channels by feeds.collectAsState()
    val pulling by refreshing.collectAsState()
    val filter = LocalFeedFilter.current
    val channel = channels[tab]?.takeIf { matches(tab, it, filter) }
    val snapshot = if (channel == null) PageSnapshot<T>() else key(channel) { observe(channel.pages.state) }
    return FeedPage(
        snapshot.asPage(current, errorLabel), { load(tab, force = true) }, { more(tab) },
        refreshing = channel != null && tab in pulling,
    )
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
