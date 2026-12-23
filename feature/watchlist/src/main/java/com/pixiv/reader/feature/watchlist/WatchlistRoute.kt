package com.pixiv.reader.feature.watchlist

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.ui.component.card.toSeriesCardData
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.layout.AdaptiveContentBox
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState

/**
 * 追更页。两种形态由入口 type 决定：作品 Tab 顶栏铃铛（type=manga）不显示分段；
 * 我的页入口为小说/漫画胶囊分段，小说段与小说 Tab 追更页签同组件、同缓存。
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    val pagedState = viewModel.stateFor(type).collectAsPagedUiState()
    val mangaOnly = initialType == WatchlistSegment.MANGA
    val notificationHostState = rememberNotificationHostState()

    UiMessageEffect(viewModel.message, notificationHostState)

    // 列表就绪后补齐：小说段取系列详情，漫画段取首话封面（数据驻留 VM，列表项本身不带）
    LaunchedEffect(pagedState.items, type) {
        when (type) {
            WatchlistViewModel.TYPE_MANGA -> viewModel.loadMangaCovers(pagedState.items)
            else -> viewModel.loadNovelInfos(pagedState.items)
        }
    }

    Scaffold(
        snackbarHost = {
            NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding())
        },
        topBar = {
            BackTopAppBar(title = stringResource(R.string.watchlist_title), onBack = onBack)
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        AdaptiveContentBox(modifier = Modifier.padding(padding)) {
            val manga = type == WatchlistViewModel.TYPE_MANGA
            WatchlistLayout(
                manga = manga,
                mangaOnly = mangaOnly,
                onSelect = { viewModel.selectType(if (it) WatchlistViewModel.TYPE_MANGA else WatchlistViewModel.TYPE_NOVEL) },
                state = pagedState,
                key = { it.id },
                data = { series ->
                    val card = series.toSeriesCardData(novelInfos[series.id], stringResource(R.string.watchlist_masked_series))
                    if (manga) card.copy(coverUrl = mangaCovers[series.id]) else card
                },
                formatCharacters = { formatCountForNovel(it) },
                onRetry = { viewModel.retry(type) },
                onLoadMore = { viewModel.loadMore(type) },
                onOpen = { if (manga) it.latest_content_id?.let(onOpenIllust) else onOpenSeries(it.id) },
                onRemove = viewModel::removeWatchlist,
            )
        }
    }
}
