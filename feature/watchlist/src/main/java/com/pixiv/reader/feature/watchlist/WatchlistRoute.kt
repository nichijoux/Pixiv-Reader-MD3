package com.pixiv.reader.feature.watchlist

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.common.model.visibleWatches
import com.pixiv.reader.core.ui.component.card.toSeriesCardData
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.AdaptiveBackPage
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState

/**
 * 追更页。两种形态由入口 type 决定：作品 Tab 顶栏铃铛（type=manga）不显示分段；
 * 我的页入口为小说/漫画胶囊分段，小说段与小说 Tab 追更页签同组件、同缓存。
 */
@Composable
fun WatchlistRoute(
    onBack: () -> Unit,
    initialType: WatchlistSegment = WatchlistSegment.NOVEL,
    onOpenSeries: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit = {},
    viewModel: WatchlistViewModel = hiltViewModel(),
) {
    val type by viewModel.type.collectAsStateWithLifecycle()
    val mangaCovers by viewModel.mangaCovers.collectAsStateWithLifecycle()
    val novelInfos by viewModel.novelInfos.collectAsStateWithLifecycle()
    val page = viewModel.stateFor(type).collectAsPagedUiState()
    val overrides by viewModel.watchStates(type).collectAsStateWithLifecycle()
    val pagedState = page.copy(items = page.items.visibleWatches(overrides) { it.id })
    val mangaOnly = initialType == WatchlistSegment.MANGA
    val notificationHostState = rememberNotificationHostState()

    UiMessageEffect(viewModel.message, notificationHostState)

    // 列表就绪后补齐：小说段取系列详情，漫画段取首话封面（数据驻留 VM，列表项本身不带）
    LaunchedEffect(pagedState.items, type) {
        val visible = pagedState.items.filterNot { it.isMasked }
        when (type) {
            WatchlistViewModel.TYPE_MANGA -> viewModel.loadMangaCovers(visible)
            else -> viewModel.loadNovelInfos(visible)
        }
    }

    AdaptiveBackPage(
        title = stringResource(R.string.watchlist_title),
        onBack = onBack,
        snackbarHost = { NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding()) },
    ) {
        val manga = type == WatchlistViewModel.TYPE_MANGA
        WatchlistLayout(
            manga = manga,
            mangaOnly = mangaOnly,
            onSelect = { viewModel.selectType(if (it) WatchlistViewModel.TYPE_MANGA else WatchlistViewModel.TYPE_NOVEL) },
            state = pagedState,
            key = { it.id },
            data = { series ->
                series.toSeriesCardData(
                    info = if (manga) null else novelInfos[series.id],
                    maskedTitle = stringResource(R.string.watchlist_masked_series),
                    mangaCover = if (manga) mangaCovers[series.id] else null,
                )
            },
            formatCharacters = { formatCountForNovel(it) },
            onRetry = { viewModel.retry(type) },
            onLoadMore = { viewModel.loadMore(type) },
            onOpen = {
                if (!it.isMasked) {
                    if (manga) it.latest_content_id?.takeIf { id -> id > 0L }?.let(onOpenIllust) else onOpenSeries(it.id)
                }
            },
            onRemove = viewModel::removeWatchlist,
        )
    }
}
