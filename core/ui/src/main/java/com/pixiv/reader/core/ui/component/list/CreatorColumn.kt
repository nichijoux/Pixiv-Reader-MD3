package com.pixiv.reader.core.ui.component.list

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.pixiv.reader.core.ui.theme.Spacing

@Composable
fun <T> CreatorColumn(
    state: PagedUiState<T>,
    id: (T) -> Long?,
    onLoadMore: () -> Unit,
    fromBookmarks: Boolean = false,
    navBarBottom: Dp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    row: @Composable (T) -> Unit,
) {
    val prefix = if (fromBookmarks) "bookmark_user" else "user"
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = Spacing.lg, end = Spacing.lg, top = if (fromBookmarks) Spacing.sm else Spacing.xs,
            bottom = Spacing.xl + navBarBottom,
        ),
        verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
    ) {
        // 用户对象可能缺失或重复，键需再拼上索引。
        itemsIndexed(state.items, key = { index, preview -> "${prefix}_${id(preview)}_$index" }) { _, preview ->
            row(preview)
        }
        loadMoreFooter(state.hasMore, state.isLoadingMore, onLoadMore, error = state.error)
    }
}
