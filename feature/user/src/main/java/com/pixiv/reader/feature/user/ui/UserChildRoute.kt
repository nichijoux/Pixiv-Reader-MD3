package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.ui.component.card.userCards
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.core.detail.state.UserListViewModel
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

@Composable
fun UserChildRoute(
    list: UserList,
    pages: PageActions,
    viewModel: UserListViewModel = hiltViewModel(),
) {
    val filter = LocalFeedFilter.current.content
    UserChildPage(
        viewModel.pages, list, userCards(pages), allowFavorite = false,
        visible = if (list == UserList.BOOKMARKS && filter.isActive) ({ it.image?.let { image -> filter.accepts(image) } == true }) else null,
    )
}
