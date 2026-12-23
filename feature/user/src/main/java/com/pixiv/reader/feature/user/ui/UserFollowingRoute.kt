package com.pixiv.reader.feature.user.ui

import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.toCreatorProfile
import com.pixiv.reader.core.ui.component.list.CreatorColumn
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
        CreatorColumn(state, { it.user?.id }, viewModel::loadMore, navBarBottom = navBarBottom) { preview ->
            CreatorProfileCard(
                profile = preview.toCreatorProfile(),
                onToggleFollow = { followed ->
                    preview.user?.id?.let { viewModel.toggleFollowUser(it, followed) }
                },
                onClick = { preview.user?.id?.let(onOpenUser) },
            )
        }
    }
}
