package com.pixiv.reader.feature.novel.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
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
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.comment.state.CommentTarget
import com.pixiv.api.PixivConstants
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.comment.ui.CommentPane
import com.pixiv.reader.core.ui.component.bookmark.BookmarkEditSheet
import com.pixiv.reader.core.ui.component.detail.HeroSeedStore
import com.pixiv.reader.core.ui.component.detail.novelCoverKey
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.component.layout.PanePlaceholder
import com.pixiv.reader.core.ui.component.layout.computeDetailActionBarBottomPadding
import com.pixiv.reader.core.ui.component.layout.rememberBottomBarAutoHideController
import com.pixiv.reader.core.ui.theme.Spacing

/**
 * 小说详情 pane（Master-Detail 右栏，小说 Tab / 排行页 / 关注页共用）。
 * 复用 [NovelViewModel]：选中项变化时 switchTo 加载，系列目录内分册点击原地替换；
 * 内容强制单栏且不显示悬浮返回（pane 宽度窄，关闭由返回手势 / 外层入口承担）。
 * pane 无外层消息收集链路，故自持 [NotificationHost]；导出复用详情页索引快照与 Worker 装配。
 */
@Composable
fun NovelDetailPane(
    selectedId: Long?,
    placeholder: String,
    onOpenReader: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onSearchTag: (String) -> Unit = {},
    commentVm: CommentListViewModel,
    viewModel: NovelViewModel,
) {
    // 关闭退场动画期间 selectedId 会先变 null，保留最后选中项避免滑出时闪现 placeholder
    var lastSelectedId by remember { mutableStateOf(selectedId) }
    if (selectedId != null) lastSelectedId = selectedId
    val currentId = lastSelectedId
    // pane 内点击系列分册会原地切目标，独立追踪当前展示 ID 防止切卡首帧旧数据与 seed 串图
    var activeId by remember(currentId) { mutableStateOf(currentId) }
    // 幂等：同 id 不重载
    LaunchedEffect(currentId) {
        if (currentId != null) {
            activeId = currentId
            viewModel.switchTo(currentId)
        }
    }
    // hero 种子在 pane 层单次消费后经参数下发：上下游各自 consume 会互相抢（取出即删）
    val heroSeed = remember(currentId) {
        currentId?.let { HeroSeedStore.consume(novelCoverKey(it)) }
    }
    // 兜底清理 pane 层未消费的残留种子，避免左栏反复点卡后进程内无界增长
    DisposableEffect(currentId) {
        onDispose {
            if (currentId != null) HeroSeedStore.clear(novelCoverKey(currentId))
        }
    }
    var showComments by remember(activeId) { mutableStateOf(false) }
    // 评论 → 详情，需先于外层 pane 关闭的 BackHandler 触发
    BackHandler(enabled = showComments) { showComments = false }
    val detailState by viewModel.uiState.collectAsStateWithLifecycle()
    val novel = detailState.novel
    val progress = detailState.progress
    val seriesNovels = detailState.seriesNovels
    val error = detailState.error?.takeIf { detailState.novelId == activeId }
    // 切卡首帧 LaunchedEffect 尚未执行，按 activeId 过滤避免闪现上一小说封面与数据
    val matchedNovel = novel?.takeIf { it.id == activeId }
    val matchedSeriesNovels = if (matchedNovel != null) seriesNovels else emptyList()
    val effectiveSeed = if (activeId == currentId) heroSeed else null
    // 开关状态机：单流收集，派生展示态 / 进行中两个只读值
    val bookmarkState by viewModel.bookmarkState.collectAsStateWithLifecycle()
    val committedRestrict by viewModel.bookmarkEditor.committedRestrict.collectAsStateWithLifecycle()
    val editorSaving by viewModel.isEditorSaving.collectAsStateWithLifecycle()
    val bookmarkPrivacy = when {
        !bookmarkState.isOn -> BookmarkPrivacy.NONE
        committedRestrict == PixivConstants.RESTRICT_PRIVATE -> BookmarkPrivacy.PRIVATE
        else -> BookmarkPrivacy.PUBLIC
    }
    val watchlistState by viewModel.watchlistState.collectAsStateWithLifecycle()
    val authorFollowState by viewModel.authorFollowState.collectAsStateWithLifecycle()
    val exportState by viewModel.exportState.collectAsStateWithLifecycle()
    var showDownloadDialog by remember(activeId) { mutableStateOf(false) }
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        when {
            activeId == null -> PanePlaceholder(text = placeholder)

            error != null && matchedNovel == null -> ErrorBox(
                message = stringResource(error.res, *error.args.toTypedArray()),
                onRetry = viewModel::load,
            )

            // pane 内点分册切到无种子目标时用整页骨架兜底；从列表点击有 seed 时直接进正文占位
            matchedNovel == null && effectiveSeed == null -> NovelDetailSkeleton()

            else -> {
                val targetId = checkNotNull(activeId)
                val motionScheme = MaterialTheme.motionScheme
                AnimatedContent(
                    targetState = showComments,
                    transitionSpec = {
                        fadeIn(motionScheme.fastEffectsSpec()) togetherWith fadeOut(motionScheme.fastEffectsSpec())
                    },
                    label = "novelPaneCommentsSwitch",
                ) { showingComments ->
                    if (showingComments) {
                        CommentPane(
                            commentVm = commentVm,
                            onOpenUser = onOpenUser,
                            onBackToDetail = { showComments = false },
                        )
                    } else {
                        val navBarStyle = LocalBottomNavBarStyle.current
                        val bottomBarPadding = computeDetailActionBarBottomPadding(navBarStyle)
                        val autoHideController = rememberBottomBarAutoHideController()
                        LaunchedEffect(targetId, navBarStyle) {
                            autoHideController.show()
                        }
                        val navBarInsetBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .nestedScroll(autoHideController.connection),
                        ) {
                            key(targetId) {
                                NovelDetailContent(
                                    detail = matchedNovel,
                                    seed = effectiveSeed,
                                    novelIdForHero = targetId,
                                    progressPercentage = progress?.takeIf { it.novelId == targetId }?.percentage,
                                    seriesNovels = matchedSeriesNovels,
                                    isAuthorFollowed = authorFollowState.isOn,
                                    isAuthorFollowing = authorFollowState.inFlight,
                                    exportState = exportState,
                                    // pane 无悬浮返回按钮，onBack 不会被触发，占位安全
                                    onBack = {},
                                    onOpenNovel = { nextId ->
                                        activeId = nextId
                                        viewModel.switchTo(nextId)
                                    },
                                    onOpenReader = onOpenReader,
                                    onOpenUser = onOpenUser,
                                    onOpenSeries = onOpenSeries,
                                    onToggleFollowAuthor = viewModel::toggleFollowAuthor,
                                    onSearchTag = onSearchTag,
                                    modifier = Modifier.fillMaxSize(),
                                    forceSingleColumn = true,
                                    showBackButton = false,
                                    bottomContentPadding = Spacing.lg + bottomBarPadding + navBarInsetBottom,
                                )
                            }
                            // 依赖非空详情（系列 id / 评论目标），数据未到达时不渲染
                            val detail = matchedNovel
                            if (detail != null) {
                                NovelActionBar(
                                    novelId = detail.id,
                                    seriesId = detail.series?.id,
                                    privacy = bookmarkPrivacy,
                                    isBookmarking = bookmarkState.inFlight,
                                    isWatchlisted = watchlistState.isOn,
                                    isWatchlisting = watchlistState.inFlight,
                                    downloading = exportState.isRunning,
                                    onBookmark = viewModel::toggleBookmark,
                                    onBookmarkLongClick = viewModel.bookmarkEditor::open,
                                    onWatchlist = viewModel::toggleWatchlist,
                                    onDownload = { showDownloadDialog = true },
                                    onComments = {
                                        showComments = true
                                        commentVm.switchTo(CommentTarget.NOVEL, targetId)
                                    },
                                    visible = autoHideController.isVisible,
                                    style = navBarStyle,
                                    // pane 操作条不自行避让导航栏：底边需与左栏列表底边一致直通屏幕底，
                                    // 导航栏避让由沉浸式页面整体方案处理
                                    navigationBarInset = false,
                                    modifier = Modifier.align(Alignment.BottomCenter),
                                )
                            }
                            NovelDetailDownloadSheet(
                                visible = showDownloadDialog && matchedNovel != null,
                                seriesId = matchedNovel?.series?.id,
                                onExport = { formatName, series ->
                                    viewModel.export(formatName, series)
                                    // 点击格式即入队，立即关弹窗并用 queued toast 反馈
                                    showDownloadDialog = false
                                },
                                onDismiss = { showDownloadDialog = false },
                            )
                        }
                    }
                }
            }
        }

        // 导航栏避让需走 contentModifier（放 modifier 会空闲占位，见 NotificationHost KDoc）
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
