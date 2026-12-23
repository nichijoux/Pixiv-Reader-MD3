package com.pixiv.reader.feature.user.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.list.PagedFeed
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.UserBookmarksViewModel
import com.pixiv.reader.feature.user.state.UserRestrictedPagedViewModel

@Composable
fun UserBookmarksRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: UserBookmarksViewModel = hiltViewModel(),
) {
    UserRestrictedListScaffold(
        titleRes = R.string.user_bookmarks_title,
        emptyTextRes = R.string.user_bookmarks_empty,
        onBack = onBack,
        viewModel = viewModel,
    ) { state, navBarBottom ->
        IllustWaterfallGrid(
            illusts = state.items,
            onItemClick = onOpenIllust,
            onLoadMore = viewModel::loadMore,
            hasMore = state.hasMore,
            isLoadingMore = state.isLoadingMore,
            error = state.error,
            contentPadding = PaddingValues(start = Spacing.md, end = Spacing.md, top = Spacing.xs, bottom = Spacing.xl + navBarBottom),
            onOpenUser = onOpenUser,
        )
    }
}

@Composable
internal fun <T> UserRestrictedListScaffold(
    @StringRes titleRes: Int,
    @StringRes emptyTextRes: Int,
    onBack: () -> Unit,
    viewModel: UserRestrictedPagedViewModel<T>,
    content: @Composable (state: PagedUiState<T>, navBarBottom: Dp) -> Unit,
) {
    val restrict by viewModel.restrict.collectAsStateWithLifecycle()
    UserRestrictedLayout(titleRes, onBack, viewModel.isSelf, restrict, viewModel::selectRestrict) {
        PagedFeed(
            paged = viewModel.paged,
            emptyText = stringResource(emptyTextRes),
            onRetry = viewModel::load,
            modifier = Modifier.weight(1f),
        ) { state ->
            content(state, WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding())
        }
    }
}
