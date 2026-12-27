package com.pixiv.reader.feature.notification

import com.pixiv.reader.shared.PageActions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineScope
import com.pixiv.reader.core.network.model.PIXIV_MESSAGES_URL
import com.pixiv.reader.core.ui.component.list.asPage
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.model.InboxItem
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.EmptyBox
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.AdaptiveBackPage
import com.pixiv.reader.core.ui.component.list.PagedFeedLayout
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.list.loadMoreFooter
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun NotificationFeed(
    inbox: InboxController,
    pages: PageActions,
    allowGroups: Boolean,
    onOpenMessages: (String) -> Unit,
    unsupported: () -> Unit,
    scope: CoroutineScope = rememberCoroutineScope(),
) {
    val frame by key(inbox) { inbox.state.collectAsState() }
    LaunchedEffect(inbox) { inbox.load(scope) }
    NotificationPage(
        state = frame.asPage(), item = { it }, onBack = pages.back,
        onRetry = { inbox.load(scope) }, onLoadMore = { inbox.load(scope, more = true) },
        groupTitle = inbox.groupTitle, signedIn = inbox.signedIn(),
        onOpenMessages = { onOpenMessages(PIXIV_MESSAGES_URL) },
    ) { item ->
        val group = (pages::openNotificationGroup).takeIf { allowGroups && inbox.groupTitle == null }
        if (!item.openNotificationLink(group, pages::openUser, pages::openIllust, pages::openNovel)) unsupported()
    }
}

@Composable
fun <T> NotificationPage(
    state: PagedUiState<T>,
    item: (T) -> InboxItem?,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onLoadMore: () -> Unit,
    groupTitle: String? = null,
    signedIn: Boolean,
    onOpenMessages: () -> Unit,
    onOpen: (InboxItem) -> Unit,
) {
    val inGroup = groupTitle != null
    val list = rememberLazyListState()
    val title = when {
        groupTitle == null -> stringResource(Res.string.notification_title)
        groupTitle.isNotBlank() -> groupTitle
        else -> stringResource(Res.string.notification_group_title)
    }
    AdaptiveBackPage(title, onBack, singleLineOverflow = if (inGroup) TextOverflow.Clip else null) {
        if (!signedIn) {
            EmptyBox(text = stringResource(Res.string.not_logged_in))
            return@AdaptiveBackPage
        }
        Column(Modifier.fillMaxSize()) {
            // 空列表或请求失败时仍允许打开私信。
            if (!inGroup) {
                NotificationTalkCard(
                    title = stringResource(Res.string.notification_talk_entry),
                    desc = stringResource(Res.string.notification_talk_desc),
                    onClick = onOpenMessages,
                )
            }
            val shown = if (state.error == null) state else state.copy(error = stringResource(Res.string.load_more_failed_retry))
            PagedFeedLayout(shown, stringResource(Res.string.notification_empty), onRetry, Modifier.weight(1f)) {
                NotificationList(
                    state = list,
                    items = it.items.mapNotNull(item),
                    inGroup = inGroup,
                    hasMore = it.hasMore,
                    isLoadingMore = it.isLoadingMore,
                    error = it.error,
                    onLoadMore = onLoadMore,
                    onOpen = onOpen,
                )
            }
        }
    }
}

@Composable
private fun NotificationList(
    state: LazyListState,
    items: List<InboxItem>,
    inGroup: Boolean,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    error: String?,
    onLoadMore: () -> Unit,
    onOpen: (InboxItem) -> Unit,
) {
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = navBarBottom),
    ) {
        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
            if (!inGroup && item.groupUnread != null) {
                NotificationGroupCard(item) { onOpen(item) }
            } else {
                NotificationRow(item) { onOpen(item) }
            }
            if (index != items.lastIndex) {
                val divider = MaterialTheme.colorScheme.outlineVariant
                HorizontalDivider(
                    color = if (inGroup) divider else divider.copy(alpha = 0.6f),
                    modifier = Modifier.padding(start = if (inGroup) 76.dp else Sizes.s72),
                )
            }
        }
        loadMoreFooter(hasMore = hasMore, isLoadingMore = isLoadingMore, onLoadMore = onLoadMore, error = error)
    }
}

@Composable
fun NotificationTalkCard(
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
internal fun NotificationRow(item: InboxItem, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.large)
            .clickable(onClick = onClick)
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        UserAvatar(name = null, avatarUrl = item.avatar, modifier = Modifier.size(Sizes.s44))
        Spacer(Modifier.width(Spacing.mdPlus))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            val time = relativeTime(item.createdAt, notificationNow())
            if (!item.isRead || time != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!item.isRead) {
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
        item.cover?.let { url ->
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
internal fun NotificationGroupCard(item: InboxItem, onClick: () -> Unit) {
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
            text = item.groupTitle?.takeIf(String::isNotBlank) ?: stringResource(Res.string.notification_group_title),
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (item.groupUnread == true) {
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
