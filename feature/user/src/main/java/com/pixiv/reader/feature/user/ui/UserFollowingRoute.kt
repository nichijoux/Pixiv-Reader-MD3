package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.toCreatorProfile
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.state.UserFollowingViewModel

@Composable
fun UserFollowingRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: UserFollowingViewModel = hiltViewModel(),
) {
    UserRestrictedListScaffold(
        titleRes = R.string.user_following_title,
        emptyTextRes = R.string.user_following_empty,
        onBack = onBack,
        viewModel = viewModel,
    ) { state, navBarBottom ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = Spacing.lg, end = Spacing.lg, top = Spacing.xs, bottom = Spacing.xl + navBarBottom),
            verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
        ) {
            // 用户对象可能缺失或重复，键需再拼上索引
            itemsIndexed(
                state.items,
                key = { index, preview -> "user_${preview.user?.id}_$index" },
            ) { _, preview ->
                CreatorProfileCard(
                    profile = preview.toCreatorProfile(),
                    onToggleFollow = { followed ->
                        preview.user?.id?.let { viewModel.toggleFollowUser(it, followed) }
                    },
                    onClick = { preview.user?.id?.let(onOpenUser) },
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
