package com.pixiv.reader.feature.notification

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.network.model.toInboxItem
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.list.PagedFeed

/**
 * 通知分组子列表（/v1/notification/view-more）：子项均为普通通知行，同样按 target_url 跳转。
 */
@Composable
fun NotificationGroupRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    viewModel: NotificationGroupViewModel = hiltViewModel(),
) {
    val passedTitle = viewModel.groupTitle
    val title = passedTitle?.takeIf { it.isNotBlank() }
        ?: stringResource(R.string.notification_group_title)

    Scaffold(
        topBar = {
            BackTopAppBar(
                title = title,
                onBack = onBack,
                singleLineOverflow = TextOverflow.Clip,
            )
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            PagedFeed(
                paged = viewModel.paged,
                emptyText = stringResource(R.string.notification_empty),
                onRetry = viewModel::load,
            ) { state ->
                NotificationList(
                    items = state.items.map { it.toInboxItem() }, inGroup = true,
                    hasMore = state.hasMore, isLoadingMore = state.isLoadingMore,
                    error = state.error, onLoadMore = viewModel::loadMore,
                ) { item ->
                    openNotificationLink(item.target, onOpenUser, onOpenIllust, onOpenNovel)
                }
            }
        }
    }
}
