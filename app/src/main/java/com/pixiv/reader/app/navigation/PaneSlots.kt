package com.pixiv.reader.app.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import com.pixiv.reader.core.comment.state.CommentListViewModel
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.detail.state.NovelViewModel
import com.pixiv.reader.core.ui.component.layout.WorkDetailTarget
import com.pixiv.reader.feature.novel.state.NovelSeriesViewModel
import com.pixiv.reader.feature.novel.ui.NovelDetailPane
import com.pixiv.reader.feature.novel.ui.NovelSeriesPane

// 平板右栏共享槽位：只共享 VM 创建与 pane 组装，导航出口由宿主按各自导航层级注入

@Composable
internal fun WorkDetailPaneSlot(
    target: WorkDetailTarget,
    navigator: AppNavigator,
    onSearchTag: ((String) -> Unit)? = null,
) {
    if (target.isNovel) {
        navigator.NovelDetailPaneSlot(
            selectedId = target.id,
            novelVm = hiltViewModel(),
            commentVm = hiltViewModel(),
            onOpenSeries = navigator::openSeries,
            onSearchTag = onSearchTag ?: navigator::searchNovelTag,
        )
    } else {
        IllustDetailWithCommentsPane(
            selectedId = target.id,
            placeholder = stringResource(com.pixiv.reader.feature.home.R.string.home_pane_placeholder),
            onOpenUser = navigator::openUser,
            onOpenViewer = navigator::openViewer,
            onSearchTag = onSearchTag ?: navigator::searchIllustTag,
            onOpenBookmarkUsers = navigator::openBookmarkUsers,
        )
    }
}

@Composable
internal fun AppNavigator.NovelDetailPaneSlot(
    selectedId: Long?,
    novelVm: NovelViewModel,
    commentVm: CommentListViewModel,
    onOpenSeries: (Long) -> Unit,
    onSearchTag: (String) -> Unit = ::searchNovelTag,
) {
    NovelDetailPane(
        selectedId = selectedId,
        placeholder = stringResource(
            com.pixiv.reader.feature.novel.R.string.novel_ranking_preview_placeholder
        ),
        onOpenReader = ::openReader,
        onOpenUser = ::openUser,
        onOpenSeries = onOpenSeries,
        onSearchTag = onSearchTag,
        commentVm = commentVm,
        viewModel = novelVm,
    )
}

@Composable
internal fun AppNavigator.NovelSeriesPaneSlot(
    selectedId: Long?,
    onOpenNovel: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    onSearchTag: (String) -> Unit = ::searchNovelTag,
) {
    val seriesVm: NovelSeriesViewModel = hiltViewModel()
    NovelSeriesPane(
        selectedId = selectedId,
        placeholder = stringResource(
            com.pixiv.reader.feature.novel.R.string.novel_series_pane_placeholder
        ),
        onOpenNovel = onOpenNovel,
        onOpenSeries = onOpenSeries,
        onOpenUser = ::openUser,
        onOpenCover = ::openCover,
        onSearchTag = onSearchTag,
        viewModel = seriesVm,
    )
}
