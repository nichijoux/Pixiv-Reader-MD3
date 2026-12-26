package com.pixiv.reader.core.detail.ui

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.model.cardCoverUrl
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.illustCards
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.image.UgoiraPlayback
import com.pixiv.reader.feature.illust.IllustDetailPage
import com.pixiv.reader.core.ui.component.detail.previewHeroSeed
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.detail.state.IllustViewModel
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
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
    pages: PageActions,
    comments: @Composable (onBackToDetail: () -> Unit) -> Unit,
    onOpenComments: (Long) -> Unit,
    viewModel: IllustViewModel,
    onSearchTag: (String) -> Unit = {},
    onOpenBookmarkUsers: ((Long) -> Unit)? = null,
) {
    WorkDetailPane(selectedId, placeholder, viewModel, ::illustCoverKey, onOpenComments, comments) { state, seed, next, show ->
        BoundIllustDetail(
            viewModel, state, seed, pages, next, onSearchTag, show, onOpenBookmarkUsers?.let { open -> { open(state.id) } }, strings = strings,
        )
    }
}

@Composable
fun BoundIllustDetail(
    viewModel: IllustViewModel,
    state: DetailSnapshot<Illust>,
    seed: HeroSeed?,
    pages: PageActions,
    onOpenIllust: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onComments: () -> Unit,
    onBookmarkUsers: (() -> Unit)?,
    strings: IllustDetailStrings = defaultIllustDetailStrings(),
    onBack: (() -> Unit)? = null,
    messages: @Composable () -> Unit = {},
) {
    val filter = LocalFeedFilter.current.content
    LaunchedEffect(viewModel, filter) { viewModel.related.filter(FeedFilter(content = filter)) }
    val related by viewModel.related.state.collectAsStateWithLifecycle()
    var failedAnimation by remember(state.id, state.source) { mutableStateOf(false) }
    IllustDetailPage(
        state, viewModel.controls(), seed, illustCards(pages), related, onBack, onComments, viewModel::download,
        onRetry = viewModel::load, onRetryRelated = viewModel.related::retry, onLoadMoreRelated = viewModel.related::more,
        onOpenIllust = onOpenIllust, onOpenRelated = { onOpenIllust(it.id) }, onSearchTag = onSearchTag,
        onBookmarkUsers = onBookmarkUsers, favorite = viewModel::toggleRelatedFavorite, relatedHeight = 150.dp,
        visible = if (filter.isActive) filter::accepts else null, strings = strings, error = viewModel.errorText(state.error),
        placeholder = state.source?.cardCoverUrl(LocalIllustDisplayConfig.current.thumbQuality),
        animation = if (failedAnimation) null else ({ width ->
            UgoiraPlayback(
                viewModel.ugoiraLoader, state.id, Modifier.fillMaxSize(), with(LocalDensity.current) { width.roundToPx() },
                onFailure = { failedAnimation = true },
            )
        }),
        messages = messages, initialId = viewModel.illustId,
        session = if (onBack == null) null else viewModel.browseSession,
        switch = viewModel::switchTo, cached = { viewModel.detail.cached(it)?.previewHeroSeed() }, requestFocus = true,
    )
}
