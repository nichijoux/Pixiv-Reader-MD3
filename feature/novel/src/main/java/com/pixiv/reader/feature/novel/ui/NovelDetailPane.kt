package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.core.detail.ui.WorkDetailPane
import androidx.compose.runtime.Composable
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.comment.state.CommentTarget
import com.pixiv.reader.core.comment.ui.CommentPane
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.ui.component.detail.novelCoverKey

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
    WorkDetailPane(
        selectedId, placeholder, viewModel, ::novelCoverKey,
        openComments = { commentVm.switchTo(CommentTarget.NOVEL, it) },
        comments = { close -> CommentPane(commentVm, onOpenUser, close) },
    ) { state, seed, next, showComments ->
        BoundNovelDetail(
            viewModel, state, seed, null, next, onOpenReader, onOpenUser, onOpenSeries, onSearchTag, showComments,
        )
    }
}
