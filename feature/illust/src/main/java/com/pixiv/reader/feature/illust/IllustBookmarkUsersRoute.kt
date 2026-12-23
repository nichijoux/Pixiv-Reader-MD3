package com.pixiv.reader.feature.illust

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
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
import com.pixiv.reader.core.ui.component.list.CreatorColumn
import com.pixiv.reader.core.ui.component.list.PagedFeed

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
                CreatorColumn(state, { it.user?.id }, viewModel::loadMore, fromBookmarks = true) { preview ->
                    val userId = preview.user?.id ?: return@CreatorColumn
                    CreatorProfileCard(
                        profile = preview.toCreatorProfile(),
                        onToggleFollow = { followed -> viewModel.toggleFollowUser(userId, followed) },
                        onClick = { onOpenUser(userId) },
                    )
                }
            }
        }
    }
}
