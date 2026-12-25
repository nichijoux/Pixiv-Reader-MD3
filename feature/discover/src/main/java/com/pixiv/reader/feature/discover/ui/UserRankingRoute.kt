package com.pixiv.reader.feature.discover.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.toCreatorProfile
import com.pixiv.reader.core.ui.component.list.CreatorListPage
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import com.pixiv.reader.feature.discover.R
import com.pixiv.reader.feature.discover.state.UserRankingViewModel

@Composable
fun UserRankingRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: UserRankingViewModel = hiltViewModel(),
) {
    LaunchedEffect(viewModel) { viewModel.load() }
    CreatorListPage(
        title = stringResource(R.string.ranking_user_title),
        emptyText = stringResource(R.string.ranking_user_empty),
        state = viewModel.paged.collectAsPagedUiState(),
        id = { it.user?.id },
        onBack = onBack,
        onRetry = viewModel::load,
        onLoadMore = viewModel::loadMore,
    ) { preview ->
        val profile = preview.toCreatorProfile()
        CreatorProfileCard(
            profile = profile,
            onToggleFollow = { nowFollowed ->
                profile.id.takeIf { it != 0L }?.let { viewModel.toggleFollow(it, nowFollowed) }
            },
            onClick = { profile.id.takeIf { it != 0L }?.let(onOpenUser) },
        )
    }
}
