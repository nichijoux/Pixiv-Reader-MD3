package com.pixiv.reader.feature.illust

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.toCreatorProfile
import com.pixiv.reader.core.ui.component.list.CreatorListPage
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState

@Composable
fun IllustBookmarkUsersRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: IllustBookmarkUsersViewModel = hiltViewModel(),
) {
    CreatorListPage(
        title = stringResource(R.string.illust_bookmark_users_title),
        emptyText = stringResource(R.string.illust_bookmark_users_empty),
        state = viewModel.paged.collectAsPagedUiState(),
        id = { it.user?.id },
        onBack = onBack,
        onRetry = viewModel::load,
        onLoadMore = viewModel::loadMore,
        fromBookmarks = true,
    ) { preview ->
        val userId = preview.user?.id ?: return@CreatorListPage
        CreatorProfileCard(
            profile = preview.toCreatorProfile(),
            onToggleFollow = { followed -> viewModel.toggleFollowUser(userId, followed) },
            onClick = { onOpenUser(userId) },
        )
    }
}
