package com.pixiv.reader.feature.novel.ui

import com.pixiv.reader.shared.PageActions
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
    pages: PageActions,
    onOpenSeries: (Long) -> Unit = pages::openSeries,
    onSearchTag: (String) -> Unit = pages::searchNovelTag,
    commentVm: CommentListViewModel,
    viewModel: NovelViewModel,
) {
    WorkDetailPane(
        selectedId, placeholder, viewModel, ::novelCoverKey,
        openComments = { commentVm.switchTo(CommentTarget.NOVEL, it) },
        comments = { close -> CommentPane(commentVm, pages::openUser, close) },
    ) { state, seed, next, showComments ->
        BoundNovelDetail(
            viewModel, state, seed, pages, onOpenNovel = next,
            onOpenSeries = onOpenSeries, onSearchTag = onSearchTag, onComments = showComments,
        )
    }
}
