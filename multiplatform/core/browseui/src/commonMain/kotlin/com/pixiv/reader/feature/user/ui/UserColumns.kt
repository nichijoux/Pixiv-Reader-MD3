package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.list.PagedFeedLayout
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.list.animateFeedItem
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun <T> PagedUserColumn(
    paged: PagedUiState<T>,
    emptyTextRes: UiStringId,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    itemKey: (Int, T) -> Any,
    loadMoreKey: String = "load_more",
    itemContent: @Composable LazyItemScope.(T) -> Unit,
) {
    PagedFeedLayout(
        state = paged,
        emptyText = stringResource(emptyTextRes),
        onRetry = onRetry,
    ) { state ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            // Scaffold 已不垫内容，尾部需自行避开系统导航栏
            contentPadding = PaddingValues(
                start = Spacing.lg,
                end = Spacing.lg,
                top = Spacing.xs,
                bottom = Spacing.xl + LocalNavBarBottomPadding.current +
                    WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
        ) {
            itemsIndexed(state.items, key = itemKey) { _, item ->
                itemContent(item)
            }
            loadMoreFooter(
                hasMore = state.hasMore,
                isLoadingMore = state.isLoadingMore,
                onLoadMore = onLoadMore,
                error = state.error,
                key = loadMoreKey,
            )
        }
    }
}

@Composable
fun <T> UserCardLazyColumn(
    items: List<T>,
    key: (T) -> Any,
    itemContent: @Composable LazyItemScope.(item: T, modifier: Modifier) -> Unit,
) {
    val motionScheme: MotionScheme = MaterialTheme.motionScheme
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.lg,
            top = Spacing.lg,
            end = Spacing.lg,
            bottom = Spacing.lg + navBarBottom,
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        items(items, key = key) { item ->
            itemContent(item, animateFeedItem(Modifier, motionScheme))
        }
    }
}
