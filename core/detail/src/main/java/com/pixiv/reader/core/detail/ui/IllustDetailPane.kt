package com.pixiv.reader.core.detail.ui

import com.pixiv.reader.core.ui.component.detail.rememberIllustDetailPagingState
import com.pixiv.reader.core.common.config.FeedFilter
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
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.detail.IllustDetailContent
import com.pixiv.reader.core.ui.component.detail.IllustDetailStrings
import com.pixiv.reader.core.ui.component.detail.defaultIllustDetailStrings
import com.pixiv.reader.core.ui.component.detail.illustCoverKey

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
    val related by viewModel.related.state.collectAsStateWithLifecycle()
    IllustDetailContent(
        state, controls, viewModel.ugoiraLoader, related, strings,
        onOpenViewer, onOpenUser, onOpenIllust, onSearchTag, viewModel::download, onComments, onBookmarkUsers,
        seed = seed, paging = paging ?: rememberIllustDetailPagingState(state.pages.size),
        inline = paging == null, padding = padding, error = viewModel.errorText(state.error), onRetry = viewModel::load,
        onLoadMoreRelated = viewModel.related::more, onRetryRelated = viewModel.related::retry,
        onToggleRelatedFavorite = viewModel::toggleRelatedFavorite,
    )
}
