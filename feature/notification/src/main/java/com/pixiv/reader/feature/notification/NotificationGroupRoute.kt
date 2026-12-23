package com.pixiv.reader.feature.notification

import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.network.model.toInboxItem
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState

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
    NotificationPage(
        state = viewModel.paged.collectAsPagedUiState(),
        item = { it.toInboxItem() },
        onBack = onBack,
        onRetry = viewModel::load,
        onLoadMore = viewModel::loadMore,
        groupTitle = viewModel.groupTitle.orEmpty(),
    ) { item ->
        openNotificationLink(item.target, onOpenUser, onOpenIllust, onOpenNovel)
    }
}
