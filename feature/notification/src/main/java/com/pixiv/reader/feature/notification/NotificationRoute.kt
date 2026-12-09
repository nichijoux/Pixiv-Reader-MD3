package com.pixiv.reader.feature.notification

import android.content.Intent
import android.util.Log
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.api.model.NotificationItem
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.list.PagedFeed
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

private const val TAG = "Notification"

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
                                text = context.getString(R.string.notification_open_browser_failed),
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
                    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = navBarBottom),
                    ) {
                        itemsIndexed(state.items, key = { _, item -> item.id }) { index, item ->
                            if (item.view_more != null) {
                                NotificationGroupCard(
                                    item = item,
                                    onClick = { onOpenGroup(item.id, item.view_more?.title) },
                                )
                            } else {
                                NotificationRow(
                                    item = item,
                                    onClick = {
                                        val handled = openNotificationTarget(item, onOpenUser, onOpenIllust, onOpenNovel)
                                        if (!handled) {
                                            notificationHost.show(
                                                text = context.getString(R.string.notification_unsupported_target),
                                                type = com.pixiv.reader.core.ui.component.feedback.NotificationType.Info,
                                            )
                                        }
                                    },
                                )
                            }
                            if (index != state.items.lastIndex) {
                                HorizontalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                    modifier = Modifier.padding(start = Sizes.s72),
                                )
                            }
                        }
                        loadMoreFooter(
                            hasMore = state.hasMore,
                            isLoadingMore = state.isLoadingMore,
                            onLoadMore = viewModel::loadMore,
                            error = state.error,
                        )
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
): Boolean {
    val target = parseNotificationTarget(item.target_url)
    // 真机上每条都打，便于收集真实 target_url 形态；Unknown 另起 W 级便于过滤
    Log.d(TAG, "通知跳转: ${item.target_url} -> $target")
    return when (target) {
        is NotificationTarget.User -> { onOpenUser(target.userId); true }
        is NotificationTarget.Illust -> { onOpenIllust(target.illustId); true }
        is NotificationTarget.Novel -> { onOpenNovel(target.novelId); true }
        NotificationTarget.Unknown -> {
            Log.w(TAG, "未识别的通知跳转目标: ${item.target_url}")
            false
        }
    }
}

@Composable
private fun NotificationTalkCard(
    title: String,
    desc: String,
    onClick: () -> Unit,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    Surface(
        onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            onClick()
        },
        interactionSource = interaction,
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.sm)
            .pressScale(interaction),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg, vertical = Spacing.mdPlus),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            AccentIconBadge(
                icon = Icons.Filled.Email,
                accent = SettingAccentBlue,
                size = Sizes.s40,
                cornerRadius = 12.dp,
                iconSize = Sizes.s20,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = Spacing.xxs),
                )
            }
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** 头像 + 文本 + 相对时间（未读蓝点）+ 右侧作品缩略图。 */
@Composable
internal fun NotificationRow(item: NotificationItem, onClick: () -> Unit) {
    val content = item.content
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UserAvatar(name = null, avatarUrl = content?.left_image, modifier = Modifier.size(Sizes.s44))
        Spacer(Modifier.width(Spacing.mdPlus))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = content?.text.orEmpty(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val time = relativeTime(item.created_datetime, System.currentTimeMillis())
            if (!item.is_read || time != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!item.is_read) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    val timeText = when (time) {
                        is RelativeTime.Res -> stringResource(time.resId, time.arg)
                        is RelativeTime.Date -> time.text
                        null -> null
                    }
                    if (timeText != null) {
                        Text(
                            text = timeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        content?.right_image?.let { url ->
            Spacer(Modifier.width(12.dp))
            PixivImage(
                url = url,
                contentDescription = null,
                modifier = Modifier
                    .size(Sizes.s44)
                    .clip(AppShapes.cardSmall),
            )
        }
    }
}

/** 分组头卡片：`view_more != null` 时才由调用方渲染。 */
@Composable
internal fun NotificationGroupCard(item: NotificationItem, onClick: () -> Unit) {
    val more = item.view_more ?: return
    Row(
        modifier = Modifier
            .padding(horizontal = Spacing.md, vertical = Spacing.xsPlus)
            .fillMaxWidth()
            .clip(AppShapes.cardLarge)
            .background(MaterialTheme.colorScheme.primaryContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.mdPlus, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(Sizes.s40)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surface),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Filled.Favorite,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Sizes.s22),
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = more.title.orEmpty(),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (more.unread_exists) {
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
            )
        }
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
        )
    }
}
