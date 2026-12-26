package com.pixiv.reader.feature.user.ui

import com.pixiv.reader.core.ui.component.card.UserEntryCard
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.shared.Destination
import com.pixiv.reader.core.detail.state.UserListViewModel
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel

@Composable
fun UserChildRoute(
    list: UserList,
    onBack: () -> Unit,
    pages: PageActions,
    viewModel: UserListViewModel = hiltViewModel(),
) {
    val filter = LocalContentFilter.current
    UserChildPage(
        viewModel.pages, list, onBack,
        visible = if (list == UserList.BOOKMARKS && filter.isActive) ({ it.image?.let { image -> filter.accepts(image) } == true }) else null,
    ) { item, visible ->
        UserEntryCard(
            item, visible, pages, { pages.navigate(Destination.Detail(item.work)) }, allowFavorite = false,
        )
    }
}
