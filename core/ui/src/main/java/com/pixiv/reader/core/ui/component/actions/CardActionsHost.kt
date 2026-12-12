package com.pixiv.reader.core.ui.component.actions

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.PersonOutline
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tag
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.rememberCoroutineScope
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.network.download.IllustBatchEnqueueResult
import com.pixiv.reader.core.network.favorite.BookmarkEditor
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.card.SeriesBookCover
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** payloadJson 是完整卡片快照，加入稍后再看时落库，用于离线还原卡片。 */
data class CardActionTarget(
    val targetType: String,
    val targetId: Long,
    val title: String? = null,
    val payloadJson: String? = null,
    val coverUrl: String? = null,
    val authorId: Long? = null,
    val authorName: String? = null,
    val tags: List<String> = emptyList(),
    val illust: Illust? = null,
    val isBookmarked: Boolean = false,
)

/**
 * 集合以进程级 StateFlow 暴露，键为 `"illust:1"` 形式；卡片收集 [blockedIds]/[blockedUserIds] 做封面模糊。
 * mutedTags 已转小写并去首尾空白，便于与作品标签实时匹配。
 */
interface CardActions {
    val readLaterIds: StateFlow<Set<String>>

    val blockedIds: StateFlow<Set<String>>

    val blockedUserIds: StateFlow<Set<Long>>

    val mutedTags: StateFlow<Set<String>>

    val quickBookmarkEditor: StateFlow<BookmarkEditor?> get() = EmptyEditorFlow

    val isQuickBookmarkSaving: StateFlow<Boolean> get() = EmptySavingFlow

    fun toggleReadLater(target: CardActionTarget)

    fun toggleBlock(targetType: String, targetId: Long)

    fun toggleBlockUser(userId: Long, userName: String? = null)

    fun toggleMutedTag(tag: String) {}

    suspend fun quickDownloadIllust(illust: Illust): IllustBatchEnqueueResult? = null

    fun openQuickBookmark(targetType: String, targetId: Long, isBookmarked: Boolean) {}

    fun saveQuickBookmark(onSuccess: () -> Unit = {}, onError: (String) -> Unit = {}) {}
}

private val EmptySavingFlow: StateFlow<Boolean> = MutableStateFlow(false)
private val EmptyEditorFlow: StateFlow<BookmarkEditor?> = MutableStateFlow(null)

/** [CardActionsHost] 经 CompositionLocal 下发，卡片侧唯一入口；showNotice 默认空操作，预览/测试环境安全。 */
@Stable
class CardActionsController internal constructor(
    private val impl: CardActions,
    internal val blockedIdsState: State<Set<String>>,
    internal val blockedUserIdsState: State<Set<Long>>,
    internal val mutedTagsState: State<Set<String>>,
    private val openMenu: (CardActionTarget) -> Unit,
    private val showNotice: (String) -> Unit = {},
) {
    val readLaterIds: StateFlow<Set<String>> get() = impl.readLaterIds

    val blockedIds: StateFlow<Set<String>> get() = impl.blockedIds

    val blockedUserIds: StateFlow<Set<Long>> get() = impl.blockedUserIds

    val mutedTags: StateFlow<Set<String>> get() = impl.mutedTags

    fun show(target: CardActionTarget) = openMenu(target)

    fun toggleReadLater(target: CardActionTarget) = impl.toggleReadLater(target)

    fun toggleBlock(targetType: String, targetId: Long) = impl.toggleBlock(targetType, targetId)

    fun toggleBlockUser(userId: Long, userName: String? = null) = impl.toggleBlockUser(userId, userName)

    fun toggleMutedTag(tag: String) = impl.toggleMutedTag(tag)

    fun openQuickBookmark(targetType: String, targetId: Long, isBookmarked: Boolean) =
        impl.openQuickBookmark(targetType, targetId, isBookmarked)

    fun showMessage(text: String) = showNotice(text)

    fun keyOf(type: String, id: Long): String = "$type:$id"
}

/**
 * 根宿主单次采集后的收藏/关注快照容器；卡片通过 `derivedStateOf` 按 ID 精准读取，
 * 避免每张卡片独立创建协程流收集器与 Lifecycle 观察者。
 */
@Stable
class FavoriteStateHolder internal constructor(
    val illustBookmarks: State<Map<Long, Boolean>>,
    val novelBookmarks: State<Map<Long, Boolean>>,
    val followedUsers: State<Map<Long, Boolean>>,
)

/** app 根 [CardActionsHost] 提供；无宿主环境为 null，卡片长按静默。 */
val LocalCardActionsHost = staticCompositionLocalOf<CardActionsController?> { null }

/** 供卡片按 ID 实时订阅最新收藏与关注覆盖状态。 */
val LocalFavoriteActions = staticCompositionLocalOf<FavoriteActions?> { null }

/** 根宿主单次采集后的收藏/关注快照，供列表卡片零协程按 ID 读取。 */
val LocalFavoriteState = staticCompositionLocalOf<FavoriteStateHolder?> { null }

/**
 * app 根部包一层（`CardActionsHost(actions) { NavHost() }`），所有列表卡片自动获得长按能力，无需逐页透传回调。
 * actions 为 null 时仅下发 null（长按无响应，预览/测试环境安全）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CardActionsHost(
    actions: CardActions?,
    modifier: Modifier = Modifier,
    favoriteActions: FavoriteActions? = null,
    content: @Composable () -> Unit,
) {
    // 全局唯一：长按另一卡片时顶替前序菜单
    var menuTarget by remember { mutableStateOf<CardActionTarget?>(null) }
    val notificationHostState = rememberNotificationHostState()
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    // 根部单次采集到 MutableState 且不在本组合体读 .value，状态变动零触发宿主重组，仅精准唤醒命中卡片
    val blockedIdsState = remember(actions) { mutableStateOf(actions?.blockedIds?.value.orEmpty()) }
    val blockedUserIdsState = remember(actions) { mutableStateOf(actions?.blockedUserIds?.value.orEmpty()) }
    val mutedTagsState = remember(actions) { mutableStateOf(actions?.mutedTags?.value.orEmpty()) }
    LaunchedEffect(actions) {
        if (actions == null) return@LaunchedEffect
        launch { actions.blockedIds.collect { blockedIdsState.value = it } }
        launch { actions.blockedUserIds.collect { blockedUserIdsState.value = it } }
        launch { actions.mutedTags.collect { mutedTagsState.value = it } }
    }

    val illustBookmarksState = remember(favoriteActions) {
        mutableStateOf(favoriteActions?.illustBookmarks?.value.orEmpty())
    }
    val novelBookmarksState = remember(favoriteActions) {
        mutableStateOf(favoriteActions?.novelBookmarks?.value.orEmpty())
    }
    val followedUsersState = remember(favoriteActions) {
        mutableStateOf(favoriteActions?.followedUsers?.value.orEmpty())
    }
    LaunchedEffect(favoriteActions) {
        if (favoriteActions == null) return@LaunchedEffect
        launch { favoriteActions.illustBookmarks.collect { illustBookmarksState.value = it } }
        launch { favoriteActions.novelBookmarks.collect { novelBookmarksState.value = it } }
        launch { favoriteActions.followedUsers.collect { followedUsersState.value = it } }
    }

    val controller = remember(actions) {
        actions?.let {
            CardActionsController(
                impl = it,
                blockedIdsState = blockedIdsState,
                blockedUserIdsState = blockedUserIdsState,
                mutedTagsState = mutedTagsState,
                openMenu = { menuTarget = it },
                showNotice = { text ->
                    notificationHostState.show(text, type = NotificationType.Info)
                },
            )
        }
    }
    val favoriteStateHolder = remember(favoriteActions) {
        favoriteActions?.let {
            FavoriteStateHolder(
                illustBookmarks = illustBookmarksState,
                novelBookmarks = novelBookmarksState,
                followedUsers = followedUsersState,
            )
        }
    }

    CompositionLocalProvider(
        LocalCardActionsHost provides controller,
        LocalFavoriteState provides favoriteStateHolder,
    ) {
        Box(modifier = modifier) {
            content()
            val quickEditor by (actions?.quickBookmarkEditor ?: EmptyEditorFlow).collectAsStateWithLifecycle()
            val canQuickBookmark = actions != null
            val target = menuTarget
            if (target != null) {
                val c = controller ?: return@Box
                val impl = actions ?: return@Box
                val readLaterIds by impl.readLaterIds.collectAsStateWithLifecycle()
                val blockedIds by impl.blockedIds.collectAsStateWithLifecycle()
                val blockedUserIds by impl.blockedUserIds.collectAsStateWithLifecycle()
                val mutedTags by impl.mutedTags.collectAsStateWithLifecycle()
                val inReadLater = c.keyOf(target.targetType, target.targetId) in readLaterIds
                val isBlocked = c.keyOf(target.targetType, target.targetId) in blockedIds
                val validAuthorId = target.authorId?.takeIf { it > 0L }
                val isAuthorBlocked = validAuthorId != null && validAuthorId in blockedUserIds
                val shareUrl = pixivShareUrl(target.targetType, target.targetId)
                fun toggleAndNotify(msgRes: Int, action: () -> Unit) {
                    action()
                    notificationHostState.show(
                        text = resources.getString(msgRes),
                        type = NotificationType.Success,
                        actionText = resources.getString(R.string.action_undo),
                        onAction = action,
                    )
                    menuTarget = null
                }
                CardActionSheet(
                    target = target,
                    inReadLater = inReadLater,
                    isBlocked = isBlocked,
                    isAuthorBlocked = isAuthorBlocked,
                    mutedTags = mutedTags,
                    canEditBookmark = canQuickBookmark &&
                        (target.targetType == "illust" || target.targetType == "novel"),
                    onDownloadIllust = target.illust?.let { illust ->
                        {
                            menuTarget = null
                            scope.launch {
                                val res = runCatching { impl.quickDownloadIllust(illust) }.getOrNull()
                                val msg = when {
                                    res == null -> null
                                    res.enqueued > 0 -> R.string.card_msg_download_enqueued to NotificationType.Success
                                    res.skippedAlreadyDone > 0 -> R.string.card_msg_download_already_done to NotificationType.Info
                                    else -> R.string.card_msg_download_busy to NotificationType.Info
                                }
                                msg?.let { (resId, type) ->
                                    notificationHostState.show(resources.getString(resId), type = type)
                                }
                            }
                        }
                    },
                    onEditBookmark = if (canQuickBookmark) {
                        {
                            menuTarget = null
                            impl.openQuickBookmark(target.targetType, target.targetId, target.isBookmarked)
                        }
                    } else {
                        null
                    },
                    onCopyId = {
                        copyTextToClipboard(context, "pixiv_id", target.targetId.toString())
                        notificationHostState.show(
                            text = resources.getString(R.string.card_msg_id_copied, target.targetId),
                            type = NotificationType.Success,
                        )
                        menuTarget = null
                    },
                    onCopyLink = {
                        copyTextToClipboard(context, "pixiv_url", shareUrl)
                        notificationHostState.show(
                            text = resources.getString(R.string.card_msg_link_copied),
                            type = NotificationType.Success,
                        )
                        menuTarget = null
                    },
                    onShareLink = {
                        val text = listOfNotNull(
                            target.title?.takeIf { it.isNotBlank() },
                            shareUrl,
                        ).joinToString("\n")
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        runCatching {
                            context.startActivity(Intent.createChooser(sendIntent, null))
                        }
                        menuTarget = null
                    },
                    onToggleReadLater = {
                        toggleAndNotify(
                            if (inReadLater) R.string.card_msg_read_later_removed else R.string.card_msg_read_later_added,
                        ) { c.toggleReadLater(target) }
                    },
                    onToggleBlock = {
                        toggleAndNotify(
                            if (isBlocked) R.string.card_msg_unblocked else R.string.card_msg_blocked,
                        ) { c.toggleBlock(target.targetType, target.targetId) }
                    },
                    onToggleBlockAuthor = validAuthorId?.let { authorId ->
                        {
                            toggleAndNotify(
                                if (isAuthorBlocked) R.string.card_msg_author_unblocked else R.string.card_msg_author_blocked,
                            ) { c.toggleBlockUser(authorId, target.authorName) }
                        }
                    },
                    onToggleMutedTag = { tag ->
                        val wasMuted = tag.trim().lowercase() in mutedTags
                        c.toggleMutedTag(tag)
                        notificationHostState.show(
                            text = resources.getString(
                                if (wasMuted) R.string.card_msg_tag_unmuted else R.string.card_msg_tag_muted,
                                tag,
                            ),
                            type = NotificationType.Success,
                            actionText = resources.getString(R.string.action_undo),
                            onAction = { c.toggleMutedTag(tag) },
                        )
                    },
                    onDismiss = { menuTarget = null },
                )
            }
            val activeEditor = quickEditor
            if (activeEditor != null && actions != null) {
                val quickSaving by actions.isQuickBookmarkSaving.collectAsStateWithLifecycle()
                BookmarkEditSheet(
                    editor = activeEditor,
                    saving = quickSaving,
                    onConfirm = {
                        actions.saveQuickBookmark(
                            onSuccess = {
                                notificationHostState.show(
                                    text = resources.getString(R.string.card_msg_bookmark_saved),
                                    type = NotificationType.Success,
                                )
                            },
                            onError = { reason ->
                                notificationHostState.show(
                                    text = resources.getString(R.string.card_msg_bookmark_failed, reason),
                                    type = NotificationType.Error,
                                )
                            },
                        )
                    },
                )
            }
            NotificationHost(
                state = notificationHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = Spacing.lg),
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun CardActionSheet(
    target: CardActionTarget,
    inReadLater: Boolean,
    isBlocked: Boolean,
    isAuthorBlocked: Boolean,
    mutedTags: Set<String>,
    canEditBookmark: Boolean,
    onDownloadIllust: (() -> Unit)?,
    onEditBookmark: (() -> Unit)?,
    onCopyId: () -> Unit,
    onCopyLink: () -> Unit,
    onShareLink: () -> Unit,
    onToggleReadLater: () -> Unit,
    onToggleBlock: () -> Unit,
    onToggleBlockAuthor: (() -> Unit)?,
    onToggleMutedTag: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val haptic = rememberHapticCue()
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
    ) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = SheetMaxWidth)
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = Spacing.lg)
                    .padding(bottom = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                CardActionPreviewHeader(
                    target = target,
                    inReadLater = inReadLater,
                    isBlocked = isBlocked || isAuthorBlocked,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    QuickUtilityButton(
                        icon = Icons.Filled.ContentCopy,
                        label = stringResource(R.string.card_action_copy_id),
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onCopyId()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    QuickUtilityButton(
                        icon = Icons.Filled.Link,
                        label = stringResource(R.string.card_action_copy_link),
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onCopyLink()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    QuickUtilityButton(
                        icon = Icons.Filled.Share,
                        label = stringResource(R.string.card_action_share),
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onShareLink()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppShapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        if (onDownloadIllust != null) {
                            CardActionRow(
                                icon = Icons.Filled.Download,
                                title = stringResource(R.string.card_action_download),
                                subtitle = stringResource(R.string.card_action_download_desc),
                                accent = SettingAccentGreen,
                                onClick = onDownloadIllust,
                            )
                        }
                        if (canEditBookmark && onEditBookmark != null) {
                            CardActionRow(
                                icon = Icons.AutoMirrored.Filled.Label,
                                title = stringResource(R.string.card_action_bookmark_edit),
                                subtitle = stringResource(R.string.card_action_bookmark_edit_desc),
                                accent = SettingAccentPink,
                                onClick = onEditBookmark,
                            )
                        }
                        CardActionRow(
                            icon = if (inReadLater) Icons.Filled.BookmarkRemove else Icons.Filled.Schedule,
                            title = stringResource(
                                if (inReadLater) R.string.card_action_read_later_remove
                                else R.string.card_action_read_later,
                            ),
                            subtitle = stringResource(
                                if (inReadLater) R.string.card_action_read_later_remove_desc
                                else R.string.card_action_read_later_desc,
                            ),
                            accent = if (inReadLater) SettingAccentOrange else SettingAccentBlue,
                            onClick = onToggleReadLater,
                        )
                    }
                }
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = AppShapes.large,
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        CardActionRow(
                            icon = if (isBlocked) Icons.Filled.Visibility else Icons.Filled.Block,
                            title = stringResource(
                                if (isBlocked) R.string.card_action_unblock else R.string.card_action_block,
                            ),
                            subtitle = stringResource(
                                if (isBlocked) R.string.card_action_unblock_desc
                                else R.string.card_action_block_desc,
                            ),
                            accent = if (isBlocked) SettingAccentGreen else Color.Unspecified,
                            destructive = !isBlocked,
                            onClick = onToggleBlock,
                        )
                        if (onToggleBlockAuthor != null) {
                            CardActionRow(
                                icon = if (isAuthorBlocked) Icons.Filled.PersonOutline else Icons.Filled.PersonOff,
                                title = stringResource(
                                    if (isAuthorBlocked) R.string.card_action_unblock_author
                                    else R.string.card_action_block_author,
                                ),
                                subtitle = stringResource(
                                    if (isAuthorBlocked) R.string.card_action_unblock_author_desc
                                    else R.string.card_action_block_author_desc,
                                ),
                                accent = if (isAuthorBlocked) SettingAccentGreen else Color.Unspecified,
                                destructive = !isAuthorBlocked,
                                onClick = onToggleBlockAuthor,
                            )
                        }
                        if (target.tags.isNotEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Spacing.lg, vertical = Spacing.md),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                                ) {
                                    AccentIconBadge(
                                        icon = Icons.Filled.Tag,
                                        accent = SettingAccentTeal,
                                        size = Sizes.s28,
                                        cornerRadius = 8.dp,
                                        iconSize = Sizes.s16,
                                    )
                                    Column {
                                        Text(
                                            text = stringResource(R.string.card_action_mute_tags),
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                        )
                                        Text(
                                            text = stringResource(R.string.card_action_mute_tags_desc),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
                                ) {
                                    target.tags.distinct().take(12).forEach { tag ->
                                        val isMuted = tag.trim().lowercase() in mutedTags
                                        FilterChip(
                                            selected = isMuted,
                                            onClick = {
                                                haptic(PixivHaptics.HapticCue.TOGGLE)
                                                onToggleMutedTag(tag)
                                            },
                                            label = {
                                                Text(
                                                    text = "#$tag",
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                )
                                            },
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.errorContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.onErrorContainer,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickUtilityButton(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    FilledTonalButton(
        onClick = onClick,
        shape = AppShapes.large,
        contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = Spacing.sm),
        modifier = modifier,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(Sizes.s16),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = Spacing.xs),
        )
    }
}

private fun pixivShareUrl(targetType: String, targetId: Long): String = when (targetType) {
    "novel" -> "https://www.pixiv.net/novel/show.php?id=$targetId"
    else -> "https://www.pixiv.net/artworks/$targetId"
}

private fun copyTextToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}

@Composable
private fun CardActionPreviewHeader(
    target: CardActionTarget,
    inReadLater: Boolean,
    isBlocked: Boolean,
) {
    val isNovel = target.targetType == "novel"
    val typeAccent = resolveAccent(if (isNovel) SettingAccentTeal else SettingAccentBlue)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val pillAlpha = if (dark) 0.18f else 0.12f
    val displayTitle = target.title?.takeIf { it.isNotBlank() } ?: "#${target.targetId}"

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = AppShapes.large,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            val thumbModifier = if (isNovel) {
                Modifier
                    .size(width = NovelThumbWidth, height = NovelThumbHeight)
                    .clip(AppShapes.small)
            } else {
                Modifier
                    .size(Sizes.s48)
                    .clip(AppShapes.cardSmall)
            }
            Box(
                modifier = thumbModifier
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                contentAlignment = Alignment.Center,
            ) {
                val contentModifier = Modifier
                    .fillMaxSize()
                    .then(if (isBlocked) Modifier.blur(10.dp) else Modifier)
                when {
                    !target.coverUrl.isNullOrBlank() -> PixivImage(
                        url = target.coverUrl,
                        contentDescription = displayTitle,
                        modifier = contentModifier,
                    )

                    isNovel -> SeriesBookCover(
                        modifier = contentModifier,
                        iconSize = Sizes.s22,
                        shape = AppShapes.small,
                    )

                    else -> AccentIconBadge(
                        icon = Icons.Filled.Image,
                        accent = SettingAccentBlue,
                        size = Sizes.s48,
                        cornerRadius = 10.dp,
                    )
                }
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StatusChip(
                        text = stringResource(if (isNovel) R.string.card_target_novel else R.string.card_target_illust),
                        containerColor = typeAccent.copy(alpha = pillAlpha),
                        contentColor = typeAccent,
                    )
                    if (inReadLater) {
                        val readLaterAccent = resolveAccent(SettingAccentAmber)
                        StatusChip(
                            text = stringResource(R.string.card_action_read_later),
                            containerColor = readLaterAccent.copy(alpha = pillAlpha),
                            contentColor = readLaterAccent,
                        )
                    }
                    if (isBlocked) {
                        StatusChip(
                            text = stringResource(R.string.card_blocked_badge),
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                val author = target.authorName?.takeIf { it.isNotBlank() }
                if (author != null) {
                    Text(
                        text = author,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StatusChip(
    text: String,
    containerColor: Color,
    contentColor: Color,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.SemiBold,
        color = contentColor,
        modifier = Modifier
            .clip(AppShapes.pill)
            .background(containerColor)
            .padding(horizontal = Spacing.sm, vertical = Spacing.xxs),
    )
}

@Composable
private fun CardActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val haptic = rememberHapticCue()
    val interactionSource = remember { MutableInteractionSource() }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val errorAlpha = if (dark) 0.18f else 0.12f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .pressScale(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onClick()
                },
            )
            .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (destructive) {
            val errorColor = MaterialTheme.colorScheme.error
            Box(
                modifier = Modifier
                    .size(Sizes.s40)
                    .background(errorColor.copy(alpha = errorAlpha), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = errorColor,
                    modifier = Modifier.size(Sizes.s20),
                )
            }
        } else {
            AccentIconBadge(
                icon = icon,
                accent = accent,
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(start = Spacing.mdPlus, end = Spacing.sm),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
                color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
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

private val SheetMaxWidth = 560.dp
private val NovelThumbWidth = 45.dp
private val NovelThumbHeight = 60.dp
