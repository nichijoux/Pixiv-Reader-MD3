package com.pixiv.reader.feature.bookmark

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.list.LazyListPrefetchEffect
import com.pixiv.reader.core.ui.component.list.LoadMoreItem
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun <T> BookmarkNovelItems(
    state: PagedUiState<T>,
    rawCount: Int,
    key: (T) -> Any,
    onLoadMore: () -> Unit,
    itemContent: @Composable (T, Modifier) -> Unit,
) {
    val motionScheme = MaterialTheme.motionScheme
    val visible = state.items
    if (visible.isEmpty()) {
        if (state.hasMore) {
            LoadMoreItem(
                isLoadingMore = state.isLoadingMore,
                onLoadMore = onLoadMore,
                error = state.error,
                itemCount = rawCount,
                autoContinueWhenEmpty = true,
            )
        } else {
            EmptyBox(
                stringResource(Res.string.content_filtered_empty),
            )
        }
        return
    }
    val listState = rememberLazyListState()
    LazyListPrefetchEffect(
        state = listState,
        itemCount = visible.size,
        hasMore = state.hasMore,
        isLoadingMore = state.isLoadingMore,
        error = state.error,
        onLoadMore = onLoadMore,
    )
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs, bottom = Spacing.xl + navBarBottom),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        items(visible, key = key) { novel ->
            itemContent(novel, animateFeedItem(Modifier, motionScheme))
        }
        loadMoreFooter(
            hasMore = state.hasMore,
            isLoadingMore = state.isLoadingMore,
            onLoadMore = onLoadMore,
            error = state.error,
        )
    }
}
