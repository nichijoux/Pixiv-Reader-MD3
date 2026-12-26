package com.pixiv.reader.feature.illust

import com.pixiv.reader.core.detail.state.UserListViewModel
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.feature.user.ui.UserChildPage
import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.toCreatorProfile

@Composable
fun IllustBookmarkUsersRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: UserListViewModel = hiltViewModel(),
) {
    UserChildPage(viewModel.pages, UserList.BOOKMARK_USERS, onBack) { item, _ ->
        CreatorProfileCard(
            profile = item.work.toCreatorProfile(),
            onToggleFollow = { followed -> viewModel.toggleFollowUser(item.work.id, followed) },
            onClick = { onOpenUser(item.work.id) },
        )
    }
}
