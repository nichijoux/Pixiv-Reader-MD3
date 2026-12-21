package com.pixiv.reader.core.detail.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.detail.state.IllustViewModel
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.detail.HeroSeedStore
import com.pixiv.reader.core.ui.component.detail.IllustDetailContent
import com.pixiv.reader.core.ui.component.detail.IllustDetailSkeleton
import com.pixiv.reader.core.ui.component.detail.IllustDetailStrings
import com.pixiv.reader.core.ui.component.detail.defaultIllustDetailStrings
import com.pixiv.reader.core.ui.component.detail.illustCoverKey
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.PanePlaceholder

/**
 * Master-Detail 右栏详情 pane：评论 UI 经 [comments] 槽位注入以避免 core:detail 反向依赖 core:comment；
 * 内嵌评论的 BackHandler 先于外层关闭 pane 触发（导航链：评论 → 详情 → 列表）。
 */
@Composable
fun IllustDetailPane(
    selectedId: Long?,
    strings: IllustDetailStrings = defaultIllustDetailStrings(),
    placeholder: String,
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    comments: @Composable (onBackToDetail: () -> Unit) -> Unit,
    onOpenComments: (Long) -> Unit,
    viewModel: IllustViewModel,
    onSearchTag: (String) -> Unit = {},
    onOpenBookmarkUsers: ((Long) -> Unit)? = null,
) {
    // 关闭退场动画期间 selectedId 会先变 null，保留最后选中项避免滑出时闪现 placeholder
    var lastSelectedId by remember { mutableStateOf(selectedId) }
    if (selectedId != null) lastSelectedId = selectedId
    val currentId = lastSelectedId
    // pane 内点击相关作品会原地切目标，独立追踪当前展示 ID 防止切卡首帧旧数据与 seed 错配
    var activeId by remember(currentId) { mutableStateOf(currentId) }
    LaunchedEffect(currentId) {
        if (currentId != null) {
            activeId = currentId
            viewModel.switchTo(currentId)
        }
    }
    // 在 pane 层单次消费种子再下发，避免与下游争抢（consume 取出即删）
    val heroSeed = remember(currentId) {
        currentId?.let { HeroSeedStore.consume(illustCoverKey(it)) }
    }
    // 命中缓存未消费或切卡销毁时兜底清理残留种子，防进程内无界增长
    DisposableEffect(currentId) {
        onDispose {
            if (currentId != null) HeroSeedStore.clear(illustCoverKey(currentId))
        }
    }
    var showComments by remember(activeId) { mutableStateOf(false) }
    BackHandler(enabled = showComments) { showComments = false }

    val detailState by viewModel.uiState.collectAsStateWithLifecycle()
    val illust = detailState.illust
    val pages = detailState.pages
    val ugoiraState by viewModel.ugoiraState.collectAsStateWithLifecycle()
    val isLoading = detailState.isLoading
    val error = detailState.error?.takeIf { detailState.illustId == activeId }
    val bookmarkState by viewModel.bookmarkState.collectAsStateWithLifecycle()
    val isBookmarked = bookmarkState.isOn
    val isBookmarking = bookmarkState.inFlight
    val editorSaving by viewModel.isEditorSaving.collectAsStateWithLifecycle()
    val authorFollowState by viewModel.authorFollowState.collectAsStateWithLifecycle()
    val isAuthorFollowed = authorFollowState.isOn
    val isAuthorFollowing = authorFollowState.inFlight
    val relatedItems by viewModel.relatedPaged.items.collectAsStateWithLifecycle()
    val relatedIsLoading by viewModel.relatedPaged.isLoading.collectAsStateWithLifecycle()
    val relatedIsLoadingMore by viewModel.relatedPaged.isLoadingMore.collectAsStateWithLifecycle()
    val relatedHasMore by viewModel.relatedPaged.hasMore.collectAsStateWithLifecycle()
    val relatedError by viewModel.relatedPaged.error.collectAsStateWithLifecycle()

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    // 切卡首帧 LaunchedEffect 尚未执行，按 activeId 过滤避免闪现上一作品封面与数据
    val matchedIllust = illust?.takeIf { it.id == activeId }
    val matchedPages = if (matchedIllust != null) pages else emptyList()
    val matchedUgoira = if (matchedIllust != null) ugoiraState else UgoiraState.Idle
    val matchedRelated = if (matchedIllust != null) relatedItems else emptyList()
    val effectiveSeed = if (activeId == currentId) heroSeed else null
    val motionScheme = MaterialTheme.motionScheme

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        when {
            activeId == null -> PanePlaceholder(text = placeholder)

            error != null && matchedIllust == null -> ErrorBox(
                message = stringResource(error.res, *error.args.toTypedArray()),
                onRetry = viewModel::load,
            )

            // 仅无种子兜底才用整页骨架；有 seed 时直接进 IllustDetailContent 用种子封面秒出占位
            matchedPages.isEmpty() && effectiveSeed == null && (isLoading || matchedIllust == null) ->
                IllustDetailSkeleton()

            else -> AnimatedContent(
                targetState = showComments,
                transitionSpec = {
                    fadeIn(motionScheme.fastEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec())
                },
                label = "illustPaneCommentsSwitch",
            ) { showingComments ->
                if (showingComments) {
                    comments { showComments = false }
                } else {
                    key(activeId) {
                        val targetId = checkNotNull(activeId)
                        IllustDetailContent(
                            illust = matchedIllust,
                            pages = matchedPages,
                            ugoiraState = matchedUgoira,
                            relatedItems = matchedRelated,
                            strings = strings,
                            onPageChange = {},
                            onOpenViewer = { page -> onOpenViewer(targetId, page) },
                            onOpenUser = onOpenUser,
                            onOpenIllust = { nextId ->
                                activeId = nextId
                                viewModel.switchTo(nextId)
                            },
                            onSearchTag = onSearchTag,
                            isAuthorFollowed = isAuthorFollowed,
                            isAuthorFollowing = isAuthorFollowing,
                            onToggleFollowAuthor = viewModel::toggleFollowAuthor,
                            isBookmarked = isBookmarked,
                            isBookmarking = isBookmarking,
                            onToggleBookmark = viewModel::toggleBookmark,
                            onBookmarkLongClick = viewModel.bookmarkEditor::open,
                            onDownload = viewModel::download,
                            onOpenComments = {
                                showComments = true
                                onOpenComments(targetId)
                            },
                            seed = effectiveSeed,
                            heroIllustId = targetId,
                            relatedIsLoading = matchedIllust != null && relatedIsLoading,
                            relatedIsLoadingMore = matchedIllust != null && relatedIsLoadingMore,
                            relatedHasMore = matchedIllust != null && relatedHasMore,
                            relatedError = if (matchedIllust != null) relatedError else null,
                            onLoadMoreRelated = viewModel::loadMoreRelated,
                            onRetryRelated = viewModel::loadRelated,
                            onToggleRelatedFavorite = viewModel::toggleRelatedFavorite,
                            onOpenBookmarkUsers = onOpenBookmarkUsers?.let { cb -> { cb(targetId) } },
                        )
                    }
                }
            }
        }

        NotificationHost(
            state = notificationHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
            contentModifier = Modifier.navigationBarsPadding(),
        )
    }

    BookmarkEditSheet(
        editor = viewModel.bookmarkEditor,
        saving = editorSaving,
        onConfirm = viewModel::saveBookmarkEditor,
    )
}
