package com.pixiv.reader.core.comment.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.R
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.comment.state.CommentTarget
import com.pixiv.reader.core.detail.state.IllustViewModel
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.ui.component.layout.WorkDetailState
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.detail.ui.IllustDetailPane
import com.pixiv.reader.core.ui.component.detail.IllustDetailStrings
import com.pixiv.reader.core.ui.component.detail.defaultIllustDetailStrings
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState

/**
 * 评论 pane（Master-Detail 右栏内嵌评论区，首页 / 作品页 / 小说页共用）。
 *
 * 复用 [CommentListViewModel]，但 core:ui 不依赖 hilt：VM 由调用方 `hiltViewModel()` 注入，并在进入评论区前
 * `switchTo(type, id)` 定位目标。返回键导航（评论 → 详情 → 列表）由外层 pane 的 BackHandler 负责，本组件只管内容。
 */
@Composable
fun CommentPane(
    commentVm: CommentListViewModel,
    onOpenUser: (Long) -> Unit,
    onBackToDetail: () -> Unit,
) {
    val sortOrder by commentVm.thread.order.collectAsStateWithLifecycle()
    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(commentVm.message, notificationHostState)
    CommentPage(sortOrder, commentVm.thread::toggleSort, onBackToDetail) { modifier ->
        BoundCommentListContent(viewModel = commentVm, onOpenUser = onOpenUser, modifier = modifier)
    }
}

/** 作品详情 + 内嵌评论右栏（Master-Detail 宿主共用），自动托管 [IllustViewModel] 与 [CommentListViewModel]。 */
@Composable
fun IllustDetailWithCommentsPane(
    selectedId: Long?,
    placeholder: String,
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onSearchTag: (String) -> Unit = {},
    onOpenBookmarkUsers: ((Long) -> Unit)? = null,
    strings: IllustDetailStrings = defaultIllustDetailStrings(),
    detailVm: IllustViewModel = hiltViewModel(),
    commentVm: CommentListViewModel = hiltViewModel(),
) {
    IllustDetailPane(
        selectedId = selectedId,
        strings = strings,
        placeholder = placeholder,
        onOpenUser = onOpenUser,
        onOpenViewer = onOpenViewer,
        comments = { onBackToDetail ->
            CommentPane(commentVm = commentVm, onOpenUser = onOpenUser, onBackToDetail = onBackToDetail)
        },
        onOpenComments = { commentVm.switchTo(CommentTarget.ILLUST, it) },
        viewModel = detailVm,
        onSearchTag = onSearchTag,
        onOpenBookmarkUsers = onOpenBookmarkUsers,
    )
}

typealias NovelPaneSlot = @Composable (Long?, NovelViewModel, CommentListViewModel, (Long) -> Unit) -> Unit
typealias SeriesPaneSlot = @Composable (Long?, (Long) -> Unit, (Long) -> Unit) -> Unit

// 多种作品共用同一个右栏，小说和系列仍由应用层注入。
@Composable
fun MixedWorkDetailPane(
    pane: WorkDetailState,
    placeholder: String,
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    onSearchTag: (String) -> Unit,
    novel: NovelPaneSlot,
    series: SeriesPaneSlot,
) {
    pane.Content { target ->
        when (target.kind) {
            WorkPaneKind.NOVEL -> novel(target.id, hiltViewModel(), hiltViewModel()) {
                pane.push(it, WorkPaneKind.SERIES)
            }
            WorkPaneKind.SERIES -> series(
                target.id, { pane.push(it, WorkPaneKind.NOVEL) }, { pane.push(it, WorkPaneKind.SERIES) },
            )
            WorkPaneKind.ILLUST -> IllustDetailWithCommentsPane(
                target.id, placeholder, onOpenUser, onOpenViewer, onSearchTag,
            )
        }
    }
}

@Composable
internal fun BoundCommentListContent(
    viewModel: CommentListViewModel,
    onOpenUser: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val thread = viewModel.thread
    val content by thread.content.collectAsStateWithLifecycle()
    val page by thread.page.collectAsStateWithLifecycle()
    val sortOrder by thread.order.collectAsStateWithLifecycle()
    val repliesLoading by thread.repliesLoading.collectAsStateWithLifecycle()
    val repliesFailed by thread.repliesFailed.collectAsStateWithLifecycle()
    val expandedReplies by thread.expandedReplies.collectAsStateWithLifecycle()
    val draft by viewModel.composer.draft.collectAsStateWithLifecycle(viewModel.composer.currentText)
    val destination by viewModel.composer.target.collectAsStateWithLifecycle()
    val stamps by viewModel.stamps.collectAsStateWithLifecycle()
    val showFilteredComments by thread.showFiltered.collectAsStateWithLifecycle()
    val translations by viewModel.translations.collectAsStateWithLifecycle()
    val translatingIds by viewModel.translatingIds.collectAsStateWithLifecycle()

    AndroidCommentFields.CommentListContent(
        comments = content.items,
        rawCommentCount = content.rawCount,
        isLoading = page.loading,
        isLoadingMore = page.loadingMore,
        hasMore = page.cursor != null,
        sortOrder = sortOrder,
        error = page.error,
        replies = content.replies,
        repliesLoading = repliesLoading,
        repliesFailed = repliesFailed,
        expandedReplies = expandedReplies,
        draft = draft,
        replyTarget = destination.reply,
        stamps = stamps,
        emptyText = stringResource(R.string.core_comment_empty),
        onLoadComments = viewModel::loadComments,
        onLoadMoreComments = viewModel::loadMoreComments,
        onOpenUser = onOpenUser,
        onReply = viewModel.composer::replyTo,
        onLoadReplies = thread::loadReplies,
        onRetryReplies = thread::retryReplies,
        onToggleRepliesExpanded = thread::toggleReplies,
        onDraftChange = viewModel.composer::edit,
        onPost = { viewModel.postComment() },
        onStampPick = { stampId -> viewModel.postComment(stampId) },
        ownUid = viewModel.ownUid,
        onDeleteComment = viewModel::deleteComment,
        filteredCount = content.hidden,
        showFilteredComments = showFilteredComments,
        onToggleShowFiltered = thread::toggleShowFiltered,
        translations = translations,
        translatingIds = translatingIds,
        onTranslateComment = viewModel::toggleTranslateComment,
        modifier = modifier,
    )
}
