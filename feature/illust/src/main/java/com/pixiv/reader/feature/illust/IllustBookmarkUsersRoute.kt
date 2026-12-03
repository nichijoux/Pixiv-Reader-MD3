package com.pixiv.reader.feature.illust

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.toCreatorProfile
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.list.PagedFeed
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IllustBookmarkUsersRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: IllustBookmarkUsersViewModel = hiltViewModel(),
) {
    Scaffold(
        topBar = {
            BackTopAppBar(
                title = stringResource(R.string.illust_bookmark_users_title),
                onBack = onBack,
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            PagedFeed(
                paged = viewModel.paged,
                emptyText = stringResource(R.string.illust_bookmark_users_empty),
                onRetry = viewModel::load,
            ) { state ->
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = Spacing.lg,
                        end = Spacing.lg,
                        top = Spacing.sm,
                        bottom = Spacing.xl + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
                ) {
                    itemsIndexed(
                        items = state.items,
                        key = { index, preview -> "bookmark_user_${preview.user?.id}_$index" },
                    ) { _, preview ->
                        val userId = preview.user?.id ?: return@itemsIndexed
                        CreatorProfileCard(
                            profile = preview.toCreatorProfile(),
                            onToggleFollow = { followed -> viewModel.toggleFollowUser(userId, followed) },
                            onClick = { onOpenUser(userId) },
                        )
                    }
                    loadMoreFooter(
                        hasMore = state.hasMore,
                        isLoadingMore = state.isLoadingMore,
                        onLoadMore = viewModel::loadMore,
                        error = state.error,
                    )
                }
            }
        }
    }
}
