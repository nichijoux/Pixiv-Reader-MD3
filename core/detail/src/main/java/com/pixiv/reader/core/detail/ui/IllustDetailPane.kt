package com.pixiv.reader.core.detail.ui

import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.ui.component.detail.DetailControls
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import com.pixiv.reader.core.ui.component.detail.IllustDetailPagingState
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.detail.state.IllustViewModel
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.detail.IllustDetailContent
import com.pixiv.reader.core.ui.component.detail.IllustDetailSkeleton
import com.pixiv.reader.core.ui.component.detail.IllustDetailStrings
import com.pixiv.reader.core.ui.component.detail.defaultIllustDetailStrings
import com.pixiv.reader.core.ui.component.detail.illustCoverKey
import com.pixiv.reader.core.ui.component.feedback.ErrorBox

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
    WorkDetailPane(selectedId, placeholder, viewModel, ::illustCoverKey, onOpenComments, comments) { state, seed, next, show ->
        BoundIllustDetail(
            viewModel, state, viewModel.controls(), seed, { onOpenViewer(state.id, it) }, onOpenUser, next,
            onSearchTag, show, onOpenBookmarkUsers?.let { open -> { open(state.id) } }, strings = strings,
        )
    }
}

@Composable
fun BoundIllustDetail(
    viewModel: IllustViewModel,
    state: DetailSnapshot<Illust>,
    controls: DetailControls,
    seed: HeroSeed?,
    onOpenViewer: (Int) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onComments: () -> Unit,
    onBookmarkUsers: (() -> Unit)?,
    strings: IllustDetailStrings = defaultIllustDetailStrings(),
    paging: IllustDetailPagingState? = null,
    padding: Dp = 0.dp,
) {
    val filter = LocalContentFilter.current
    LaunchedEffect(viewModel, filter) { viewModel.related.filter(FeedFilter(content = filter)) }
    if (state.source == null) {
        if (state.error != null) {
            ErrorBox(viewModel.errorText(state.error), viewModel::load)
            return
        }
        if (seed == null) {
            IllustDetailSkeleton()
            return
        }
    }
    val related by viewModel.related.state.collectAsStateWithLifecycle()
    val animation by viewModel.ugoiraState.collectAsStateWithLifecycle()
    val loaded = state.source != null
    IllustDetailContent(
        illust = state.source, projected = state.work, pages = state.pages,
        ugoiraState = if (loaded) animation else UgoiraState.Idle,
        relatedItems = if (loaded) related.items else emptyList(), strings = strings,
        onOpenViewer = onOpenViewer, onOpenUser = onOpenUser, onOpenIllust = onOpenIllust, onSearchTag = onSearchTag,
        isAuthorFollowed = controls.followed, isAuthorFollowing = controls.following, onToggleFollowAuthor = controls.follow,
        isBookmarked = controls.bookmarked, isBookmarking = controls.bookmarking, isPrivateBookmark = controls.privateOnly,
        seriesWatchlistState = controls.watch, onToggleWatchlist = controls.toggleWatch,
        onToggleBookmark = controls.bookmark, onBookmarkLongClick = controls.edit, onDownload = viewModel::download,
        onOpenComments = onComments, onOpenBookmarkUsers = onBookmarkUsers,
        seed = seed, heroIllustId = state.id, pagingState = paging, bottomContentPadding = padding,
        showPaneActions = paging == null, expandableIntro = paging == null || currentWindowSizeClass() == WindowSizeClass.Compact,
        relatedIsLoading = loaded && related.loading, relatedIsLoadingMore = loaded && related.appending,
        relatedHasMore = loaded && related.cursor != null, relatedError = if (loaded) related.error else null,
        onLoadMoreRelated = viewModel.related::more, onRetryRelated = viewModel.related::retry,
        onToggleRelatedFavorite = viewModel::toggleRelatedFavorite,
    )
}
