package com.pixiv.reader.feature.notification

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.api.model.NotificationItem
import com.pixiv.reader.core.network.model.toInboxItem
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.list.PagedFeed

/**
 * 通知中心（/v1/notification/list）。`view_more != null` 的行是分组头，点击进子列表页。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotificationRoute(
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenGroup: (groupId: Long, title: String?) -> Unit,
    viewModel: NotificationViewModel = hiltViewModel(),
) {
    Scaffold(
        topBar = {
            BackTopAppBar(title = stringResource(R.string.notification_title), onBack = onBack)
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            val context = LocalContext.current
            val resources = LocalResources.current
            val notificationHost = com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState()
            Column(modifier = Modifier.fillMaxSize()) {
                // 私信入口固定置于列表上方，避免通知列表为空或加载失败时一并消失
                NotificationTalkCard(
                    title = stringResource(R.string.notification_talk_entry),
                    desc = stringResource(R.string.notification_talk_desc),
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    android.net.Uri.parse("https://www.pixiv.net/message.php"),
                                ),
                            )
                        }.onFailure {
                            notificationHost.show(
                                text = resources.getString(R.string.notification_open_browser_failed),
                                type = com.pixiv.reader.core.ui.component.feedback.NotificationType.Error,
                            )
                        }
                    },
                )
                PagedFeed(
                    paged = viewModel.paged,
                    emptyText = stringResource(R.string.notification_empty),
                    onRetry = viewModel::load,
                    modifier = Modifier.weight(1f),
                ) { state ->
                    NotificationList(
                        items = state.items.map { it.toInboxItem() }, inGroup = false,
                        hasMore = state.hasMore, isLoadingMore = state.isLoadingMore,
                        error = state.error, onLoadMore = viewModel::loadMore,
                    ) { item ->
                        if (item.groupUnread != null) {
                            onOpenGroup(item.id, item.groupTitle)
                        } else if (!openNotificationLink(item.target, onOpenUser, onOpenIllust, onOpenNovel)) {
                            notificationHost.show(
                                text = resources.getString(R.string.notification_unsupported_target),
                                type = com.pixiv.reader.core.ui.component.feedback.NotificationType.Info,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal fun openNotificationTarget(
    item: NotificationItem,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
): Boolean = openNotificationLink(item.target_url, onOpenUser, onOpenIllust, onOpenNovel)
