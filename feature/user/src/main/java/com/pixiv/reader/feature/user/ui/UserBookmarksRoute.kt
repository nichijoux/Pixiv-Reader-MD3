package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.detail.state.UserListViewModel
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

@Composable
fun UserBookmarksRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: UserListViewModel = hiltViewModel(),
) {
    val filter = LocalContentFilter.current
    UserChildPage(
        viewModel.pages, UserList.BOOKMARKS, onBack,
        visible = if (filter.isActive) ({ it.image?.let { image -> filter.accepts(image) } == true }) else null,
    ) { item, visible ->
        UserArtwork(item, visible, onOpenIllust, onOpenUser)
    }
}
