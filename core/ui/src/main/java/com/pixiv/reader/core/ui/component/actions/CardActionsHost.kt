package com.pixiv.reader.core.ui.component.actions

import com.pixiv.reader.core.interaction.FilterTarget
import com.pixiv.reader.core.interaction.LocalResult
import com.pixiv.reader.core.interaction.WorkActions
import kotlinx.coroutines.CancellationException
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.ToggleUiState
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.network.download.IllustBatchEnqueueResult
import com.pixiv.reader.core.network.favorite.BookmarkEditor
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.NotificationHostState
import com.pixiv.reader.core.ui.component.feedback.NotificationType
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.theme.Spacing
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** payloadJson/payloadProvider 是完整卡片快照，仅加入稍后再看时按需序列化落库，用于离线还原卡片。 */
data class CardActionTarget(
    override val targetType: String,
    override val targetId: Long,
    override val title: String? = null,
    val payloadJson: String? = null,
    val payloadProvider: (() -> String?)? = null,
    override val coverUrl: String? = null,
    val authorId: Long? = null,
    override val authorName: String? = null,
    override val tags: List<String> = emptyList(),
    val illust: Illust? = null,
    val isBookmarked: Boolean? = false,
    val localOnly: Boolean = false,
) : CardSheetTarget {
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

    suspend fun setReadLater(target: CardActionTarget, enabled: Boolean): LocalResult?

    suspend fun setFilter(target: FilterTarget, enabled: Boolean): LocalResult?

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

    fun show(target: CardActionTarget) {
        if (WorkActions.forWork(target.targetType, target.targetId, target.localOnly) != null) openMenu(target)
    }

    fun openQuickBookmark(targetType: String, targetId: Long, isBookmarked: Boolean) =
        impl.openQuickBookmark(targetType, targetId, isBookmarked)

    fun showMessage(text: String) = showNotice(text)
}

/**
 * 根宿主单次采集后的收藏/关注快照容器；卡片通过 `derivedStateOf` 按 ID 精准读取，
 * 避免每张卡片独立创建协程流收集器与 Lifecycle 观察者。
 */
@Stable
class FavoriteStateHolder internal constructor(
    val illustBookmarks: State<Map<Long, Boolean>>,
    val novelBookmarks: State<Map<Long, Boolean>>,
    val followStates: State<Map<Long, ToggleUiState>>,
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
    val followStatesState = remember(favoriteActions) {
        mutableStateOf(favoriteActions?.followStates?.value.orEmpty())
    }
    LaunchedEffect(favoriteActions) {
        if (favoriteActions == null) return@LaunchedEffect
        launch { favoriteActions.illustBookmarks.collect { illustBookmarksState.value = it } }
        launch { favoriteActions.novelBookmarks.collect { novelBookmarksState.value = it } }
        launch { favoriteActions.followStates.collect { followStatesState.value = it } }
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
                followStates = followStatesState,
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
    menuTargetState: MutableState<CardActionTarget?>,
    blockedIdsState: State<Set<String>>,
    blockedUserIdsState: State<Set<Long>>,
    mutedTagsState: State<Set<String>>,
    notificationHostState: NotificationHostState,
) {
    // 收起菜单不应取消已经确认的入队、持久化或通知操作。
    val scope = rememberCoroutineScope()
    val target = menuTargetState.value ?: return
    val work = WorkActions.forWork(target.targetType, target.targetId, target.localOnly) ?: return
    val context = LocalContext.current
    val resources = LocalResources.current
    val readLaterIds by actions.readLaterIds.collectAsStateWithLifecycle()
    val blockedIds = blockedIdsState.value
    val blockedUserIds = blockedUserIdsState.value
    val mutedTags = mutedTagsState.value
    val inReadLater = work.key in readLaterIds
    val isBlocked = work.key in blockedIds
    val validAuthorId = target.authorId?.takeIf { it > 0L }
    val isAuthorBlocked = validAuthorId != null && validAuthorId in blockedUserIds
    fun perform(action: suspend () -> Unit) {
        scope.launch {
            try {
                action()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (failure: Exception) {
                notificationHostState.show(
                    text = resources.getString(CoreR.string.core_msg_action_failed, failure.message.orEmpty()),
                    type = NotificationType.Error,
                )
            }
        }
    }

    fun notifyChange(text: String, action: suspend () -> LocalResult?) {
        perform {
            val result = action() ?: return@perform
            notificationHostState.show(
                text = text,
                type = NotificationType.Success,
                actionText = resources.getString(R.string.action_undo),
                onAction = { perform(result.undo) },
            )
        }
    }

    CardActionSheet(
        target = target,
        inReadLater = inReadLater,
        isBlocked = isBlocked,
        isAuthorBlocked = isAuthorBlocked,
        mutedTags = mutedTags,
        canEditBookmark = work.canBookmark && target.isBookmarked != null,
        onDownloadIllust = target.illust?.takeIf { work.canDownload }?.let { illust ->
            {
                perform {
                    val res = actions.quickDownloadIllust(illust)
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
            perform {
                copyTextToClipboard(context, "pixiv_id", target.targetId.toString())
                notificationHostState.show(resources.getString(R.string.card_msg_id_copied, target.targetId))
            }
        },
        onCopyLink = {
            perform {
                copyTextToClipboard(context, "pixiv_url", work.url)
                notificationHostState.show(resources.getString(R.string.card_msg_link_copied))
            }
        },
        onShareLink = {
            perform {
                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, work.share(target.title))
                }
                context.startActivity(Intent.createChooser(sendIntent, null))
            }
        },
        onToggleReadLater = {
            val message = if (inReadLater) R.string.card_msg_read_later_removed else R.string.card_msg_read_later_added
            notifyChange(resources.getString(message)) { actions.setReadLater(target, !inReadLater) }
        },
        onToggleBlock = {
            val message = if (isBlocked) R.string.card_msg_unblocked else R.string.card_msg_blocked
            notifyChange(resources.getString(message)) { actions.setFilter(FilterTarget.Work(work.key), !isBlocked) }
        },
        onToggleBlockAuthor = validAuthorId?.let { authorId ->
            {
                val message = if (isAuthorBlocked) R.string.card_msg_author_unblocked else R.string.card_msg_author_blocked
                notifyChange(resources.getString(message)) {
                    actions.setFilter(FilterTarget.Author(authorId, target.authorName), !isAuthorBlocked)
                }
            }
        },
        onToggleMutedTag = { tag ->
            val wasMuted = tag.trim().lowercase() in mutedTags
            val message = if (wasMuted) R.string.card_msg_tag_unmuted else R.string.card_msg_tag_muted
            notifyChange(resources.getString(message, tag)) { actions.setFilter(FilterTarget.Tag(tag), !wasMuted) }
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

private fun copyTextToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
}
