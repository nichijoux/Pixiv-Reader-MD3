package com.pixiv.reader.core.ui.component.actions

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.material.icons.filled.ExpandMore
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
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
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
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.graphics.graphicsLayer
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
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState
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

/** payloadJson/payloadProvider 是完整卡片快照，仅加入稍后再看时按需序列化落库，用于离线还原卡片。 */
data class CardActionTarget(
    val targetType: String,
    val targetId: Long,
    val title: String? = null,
    val payloadJson: String? = null,
    val payloadProvider: (() -> String?)? = null,
    val coverUrl: String? = null,
    val authorId: Long? = null,
    val authorName: String? = null,
    val tags: List<String> = emptyList(),
    val illust: Illust? = null,
    val isBookmarked: Boolean? = false,
) {
    fun resolvePayloadJson(): String? = payloadJson ?: payloadProvider?.invoke()
}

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
    blockedIdsState: State<Set<String>>,
    blockedUserIdsState: State<Set<Long>>,
    mutedTagsState: State<Set<String>>,
    private val openMenu: (CardActionTarget) -> Unit,
    private val showNotice: (String) -> Unit = {},
) {
    internal val blockRules by derivedStateOf {
        CardBlockRules(blockedIdsState.value, blockedUserIdsState.value, mutedTagsState.value)
    }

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
@Composable
fun CardActionsHost(
    actions: CardActions?,
    modifier: Modifier = Modifier,
    favoriteActions: FavoriteActions? = null,
    content: @Composable () -> Unit,
) {
    // 全局唯一：仅由独立 CardActionsOverlay 读取 .value，确保开关弹窗不触发外层与 content() 重组
    val menuTargetState = remember { mutableStateOf<CardActionTarget?>(null) }
    val notificationHostState = rememberNotificationHostState()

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
                openMenu = { menuTargetState.value = it },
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
            if (actions != null && controller != null) {
                CardActionSheetOverlay(
                    actions = actions,
                    controller = controller,
                    menuTargetState = menuTargetState,
                    blockedIdsState = blockedIdsState,
                    blockedUserIdsState = blockedUserIdsState,
                    mutedTagsState = mutedTagsState,
                    notificationHostState = notificationHostState,
                )
                QuickBookmarkOverlay(
                    actions = actions,
                    notificationHostState = notificationHostState,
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

@Composable
private fun CardActionSheetOverlay(
    actions: CardActions,
    controller: CardActionsController,
    menuTargetState: MutableState<CardActionTarget?>,
    blockedIdsState: State<Set<String>>,
    blockedUserIdsState: State<Set<Long>>,
    mutedTagsState: State<Set<String>>,
    notificationHostState: NotificationHostState,
) {
    val target = menuTargetState.value ?: return
    val context = LocalContext.current
    val resources = LocalResources.current
    // 使用外层存活于 Sheet 生命周期之上的 scope，确保弹窗收起时不取消后台下载入队
    val scope = rememberCoroutineScope()
    val readLaterIds by actions.readLaterIds.collectAsStateWithLifecycle()
    val blockedIds = blockedIdsState.value
    val blockedUserIds = blockedUserIdsState.value
    val mutedTags = mutedTagsState.value
    val inReadLater = controller.keyOf(target.targetType, target.targetId) in readLaterIds
    val isBlocked = controller.keyOf(target.targetType, target.targetId) in blockedIds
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
    }

    CardActionSheet(
        target = target,
        inReadLater = inReadLater,
        isBlocked = isBlocked,
        isAuthorBlocked = isAuthorBlocked,
        mutedTags = mutedTags,
        canEditBookmark = target.isBookmarked != null && (target.targetType == "illust" || target.targetType == "novel"),
        onDownloadIllust = target.illust?.let { illust ->
            {
                scope.launch {
                    val res = runCatching { actions.quickDownloadIllust(illust) }.getOrNull()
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
        onEditBookmark = {
            target.isBookmarked?.let { actions.openQuickBookmark(target.targetType, target.targetId, it) }
        },
        onCopyId = {
            copyTextToClipboard(context, "pixiv_id", target.targetId.toString())
            notificationHostState.show(
                text = resources.getString(R.string.card_msg_id_copied, target.targetId),
                type = NotificationType.Success,
            )
        },
        onCopyLink = {
            copyTextToClipboard(context, "pixiv_url", shareUrl)
            notificationHostState.show(
                text = resources.getString(R.string.card_msg_link_copied),
                type = NotificationType.Success,
            )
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
        },
        onToggleReadLater = {
            toggleAndNotify(
                if (inReadLater) R.string.card_msg_read_later_removed else R.string.card_msg_read_later_added,
            ) { controller.toggleReadLater(target) }
        },
        onToggleBlock = {
            toggleAndNotify(
                if (isBlocked) R.string.card_msg_unblocked else R.string.card_msg_blocked,
            ) { controller.toggleBlock(target.targetType, target.targetId) }
        },
        onToggleBlockAuthor = validAuthorId?.let { authorId ->
            {
                toggleAndNotify(
                    if (isAuthorBlocked) R.string.card_msg_author_unblocked else R.string.card_msg_author_blocked,
                ) { controller.toggleBlockUser(authorId, target.authorName) }
            }
        },
        onToggleMutedTag = { tag ->
            val wasMuted = tag.trim().lowercase() in mutedTags
            controller.toggleMutedTag(tag)
            notificationHostState.show(
                text = resources.getString(
                    if (wasMuted) R.string.card_msg_tag_unmuted else R.string.card_msg_tag_muted,
                    tag,
                ),
                type = NotificationType.Success,
                actionText = resources.getString(R.string.action_undo),
                onAction = { controller.toggleMutedTag(tag) },
            )
        },
        onDismiss = { dismissed ->
            // 按引用比对避免旧菜单收起动画结束后误清空刚打开的新菜单
            if (menuTargetState.value === dismissed) {
                menuTargetState.value = null
            }
        },
    )
}

@Composable
private fun QuickBookmarkOverlay(
    actions: CardActions,
    notificationHostState: NotificationHostState,
) {
    val activeEditor by actions.quickBookmarkEditor.collectAsStateWithLifecycle()
    val editor = activeEditor ?: return
    val resources = LocalResources.current
    val quickSaving by actions.isQuickBookmarkSaving.collectAsStateWithLifecycle()
    BookmarkEditSheet(
        editor = editor,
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class, ExperimentalLayoutApi::class)
@Composable
private fun CardActionSheet(
    target: CardActionTarget,
    inReadLater: Boolean,
    isBlocked: Boolean,
    isAuthorBlocked: Boolean,
    mutedTags: Set<String>,
    canEditBookmark: Boolean,
    onDownloadIllust: (() -> Unit)?,
    onEditBookmark: () -> Unit,
    onCopyId: () -> Unit,
    onCopyLink: () -> Unit,
    onShareLink: () -> Unit,
    onToggleReadLater: () -> Unit,
    onToggleBlock: () -> Unit,
    onToggleBlockAuthor: (() -> Unit)?,
    onToggleMutedTag: (String) -> Unit,
    onDismiss: (CardActionTarget) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val sheetScope = rememberCoroutineScope()
    val haptic = rememberHapticCue()
    var isDismissing by remember(target) { mutableStateOf(false) }
    var tagsExpanded by remember(target.targetType, target.targetId) { mutableStateOf(false) }
    val uniqueTags = remember(target.tags) { target.tags.distinct().take(12) }

    fun dismissSheet(afterHide: (() -> Unit)? = null) {
        if (isDismissing) return
        isDismissing = true
        sheetScope.launch {
            var completed = false
            try {
                sheetState.hide()
                completed = true
            } finally {
                onDismiss(target)
                if (completed) afterHide?.invoke()
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { onDismiss(target) },
        sheetState = sheetState,
        shape = SheetTopShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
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
                    .padding(bottom = Spacing.md),
                verticalArrangement = Arrangement.spacedBy(Spacing.smPlus),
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
                            if (isDismissing) return@QuickUtilityButton
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onCopyId()
                            dismissSheet()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    QuickUtilityButton(
                        icon = Icons.Filled.Link,
                        label = stringResource(R.string.card_action_copy_link),
                        onClick = {
                            if (isDismissing) return@QuickUtilityButton
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onCopyLink()
                            dismissSheet()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    QuickUtilityButton(
                        icon = Icons.Filled.Share,
                        label = stringResource(R.string.card_action_share),
                        onClick = {
                            if (isDismissing) return@QuickUtilityButton
                            haptic(PixivHaptics.HapticCue.SELECT)
                            dismissSheet(afterHide = onShareLink)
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
                                accent = SettingAccentGreen,
                                onClick = {
                                    if (isDismissing) return@CardActionRow
                                    onDownloadIllust()
                                    dismissSheet()
                                },
                            )
                        }
                        if (canEditBookmark) {
                            CardActionRow(
                                icon = Icons.AutoMirrored.Filled.Label,
                                title = stringResource(R.string.card_action_bookmark_edit),
                                accent = SettingAccentPink,
                                onClick = {
                                    if (isDismissing) return@CardActionRow
                                    dismissSheet(afterHide = onEditBookmark)
                                },
                            )
                        }
                        CardActionRow(
                            icon = if (inReadLater) Icons.Filled.BookmarkRemove else Icons.Filled.Schedule,
                            title = stringResource(
                                if (inReadLater) R.string.card_action_read_later_remove
                                else R.string.card_action_read_later,
                            ),
                            accent = if (inReadLater) SettingAccentOrange else SettingAccentBlue,
                            onClick = {
                                if (isDismissing) return@CardActionRow
                                onToggleReadLater()
                                dismissSheet()
                            },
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
                            accent = if (isBlocked) SettingAccentGreen else Color.Unspecified,
                            destructive = !isBlocked,
                            onClick = {
                                if (isDismissing) return@CardActionRow
                                onToggleBlock()
                                dismissSheet()
                            },
                        )
                        if (onToggleBlockAuthor != null) {
                            CardActionRow(
                                icon = if (isAuthorBlocked) Icons.Filled.PersonOutline else Icons.Filled.PersonOff,
                                title = stringResource(
                                    if (isAuthorBlocked) R.string.card_action_unblock_author
                                    else R.string.card_action_block_author,
                                ),
                                accent = if (isAuthorBlocked) SettingAccentGreen else Color.Unspecified,
                                destructive = !isAuthorBlocked,
                                onClick = {
                                    if (isDismissing) return@CardActionRow
                                    onToggleBlockAuthor()
                                    dismissSheet()
                                },
                            )
                        }
                        if (uniqueTags.isNotEmpty()) {
                            val motionScheme = MaterialTheme.motionScheme
                            val mutedCount = remember(uniqueTags, mutedTags) {
                                uniqueTags.count { it.trim().lowercase() in mutedTags }
                            }
                            val badgeText = if (mutedCount > 0) {
                                "$mutedCount/${uniqueTags.size}"
                            } else {
                                "${uniqueTags.size}"
                            }
                            val chevronRotation = animateFloatAsState(
                                targetValue = if (tagsExpanded) 180f else 0f,
                                animationSpec = motionScheme.fastEffectsSpec(),
                                label = "tagsChevronRotation",
                            )
                            // 默认折叠：避免首帧一次组合测量多枚 FilterChip 并压低弹层初始高度
                            CardActionRow(
                                icon = Icons.Filled.Tag,
                                title = stringResource(R.string.card_action_mute_tags),
                                accent = SettingAccentTeal,
                                trailingText = badgeText,
                                trailingIcon = Icons.Filled.ExpandMore,
                                trailingIconRotation = chevronRotation::value,
                                onClick = { tagsExpanded = !tagsExpanded },
                            )
                            AnimatedVisibility(
                                visible = tagsExpanded,
                                enter = expandVertically(motionScheme.fastSpatialSpec()) +
                                    fadeIn(motionScheme.fastEffectsSpec()),
                                exit = shrinkVertically(motionScheme.fastSpatialSpec()) +
                                    fadeOut(motionScheme.fastEffectsSpec()),
                            ) {
                                FlowRow(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = Spacing.mdPlus, end = Spacing.mdPlus, bottom = Spacing.md),
                                    horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                                    verticalArrangement = Arrangement.spacedBy(Spacing.xxs),
                                ) {
                                    uniqueTags.forEach { tag ->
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
                .padding(Spacing.smPlus),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            val thumbModifier = if (isNovel) {
                Modifier
                    .size(width = NovelThumbWidth, height = NovelThumbHeight)
                    .clip(AppShapes.small)
            } else {
                Modifier
                    .size(Sizes.s44)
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
                        size = Sizes.s44,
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
    accent: Color,
    destructive: Boolean = false,
    trailingText: String? = null,
    trailingIcon: ImageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
    trailingIconRotation: (() -> Float)? = null,
    onClick: () -> Unit,
) {
    val haptic = rememberHapticCue()
    val interactionSource = remember { MutableInteractionSource() }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val errorAlpha = if (dark) 0.18f else 0.12f

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 50.dp)
            .pressScale(interactionSource = interactionSource)
            .clickable(
                interactionSource = interactionSource,
                indication = LocalIndication.current,
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onClick()
                },
            )
            .padding(horizontal = Spacing.mdPlus, vertical = Spacing.smPlus),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (destructive) {
            val errorColor = MaterialTheme.colorScheme.error
            Box(
                modifier = Modifier
                    .size(Sizes.s36)
                    .background(errorColor.copy(alpha = errorAlpha), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = errorColor,
                    modifier = Modifier.size(Sizes.s18),
                )
            }
        } else {
            AccentIconBadge(
                icon = icon,
                accent = accent,
                size = Sizes.s36,
                cornerRadius = 10.dp,
                iconSize = Sizes.s18,
            )
        }
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = Spacing.md, end = Spacing.sm),
        )
        if (!trailingText.isNullOrEmpty()) {
            Text(
                text = trailingText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = Spacing.xs),
            )
        }
        Icon(
            imageVector = trailingIcon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = if (trailingIconRotation != null) {
                Modifier.graphicsLayer { rotationZ = trailingIconRotation() }
            } else {
                Modifier
            },
        )
    }
}

private val SheetTopShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val SheetMaxWidth = 560.dp
private val NovelThumbWidth = 38.dp
private val NovelThumbHeight = 50.dp
