package com.pixiv.reader.core.comment.ui

import androidx.compose.runtime.Composable
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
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

@Composable
fun CommentPane(
    commentVm: CommentListViewModel,
    onOpenUser: (Long) -> Unit,
    onBackToDetail: () -> Unit,
    inline: Boolean = true,
) {
    UiMessageEffect(commentVm.message, rememberNotificationHostState())
    AndroidCommentFields.CommentScreen(
        session = commentVm.comments, ownUid = commentVm.ownUid, inline = inline,
        onBack = onBackToDetail, onOpenUser = onOpenUser,
        submit = commentVm::postComment, onDelete = commentVm::deleteComment,
    )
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
