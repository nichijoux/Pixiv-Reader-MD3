package com.pixiv.reader.feature.manga

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.NotificationHost
import com.pixiv.reader.core.ui.component.feedback.UiMessageEffect
import com.pixiv.reader.core.ui.component.feedback.rememberNotificationHostState
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallSkeleton
import com.pixiv.reader.core.ui.component.layout.BackTopAppBar

/**
 * 漫画系列详情（路由 `illust_series/{seriesId}`）：头部 + 系列内作品瀑布流（触底分页）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MangaSeriesRoute(
    onBack: () -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    viewModel: MangaSeriesViewModel = hiltViewModel(),
) {
    val detail by viewModel.detail.collectAsStateWithLifecycle()
    val watchlistState by viewModel.watchlistState.collectAsStateWithLifecycle()
    val items by viewModel.paged.items.collectAsStateWithLifecycle()
    val isLoading by viewModel.paged.isLoading.collectAsStateWithLifecycle()
    val isLoadingMore by viewModel.paged.isLoadingMore.collectAsStateWithLifecycle()
    val hasMore by viewModel.paged.hasMore.collectAsStateWithLifecycle()
    val error by viewModel.paged.error.collectAsStateWithLifecycle()

    val notificationHostState = rememberNotificationHostState()
    UiMessageEffect(viewModel.message, notificationHostState)

    Scaffold(
        snackbarHost = {
            NotificationHost(notificationHostState, modifier = Modifier.navigationBarsPadding())
        },
        topBar = {
            BackTopAppBar(title = stringResource(R.string.manga_series_title), onBack = onBack)
        },
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        modifier = Modifier.fillMaxSize(),
    ) { padding ->
        when {
            isLoading && detail == null -> IllustWaterfallSkeleton(
                modifier = Modifier.padding(padding),
                // 头部骨架要与真实 SeriesHeader 结构对齐，否则加载态会跳一下
                header = { MangaSeriesHeaderSkeleton() },
            )
            error != null && detail == null -> ErrorBox(
                message = error.orEmpty(),
                onRetry = viewModel::load,
                modifier = Modifier.padding(padding),
            )

            else -> IllustWaterfallGrid(
                illusts = items,
                onItemClick = onOpenIllust,
                onLoadMore = viewModel::loadMore,
                hasMore = hasMore,
                isLoadingMore = isLoadingMore,
                error = error,
                modifier = Modifier.padding(padding),
                onOpenUser = onOpenUser,
                header = {
                    MangaSeriesHeader(
                        coverUrl = items.firstOrNull()?.image_urls?.let { it.medium ?: it.square_medium },
                        title = detail?.title.orEmpty(),
                        caption = detail?.caption,
                        authorId = detail?.user?.id ?: items.firstOrNull()?.user?.id,
                        authorName = detail?.user?.name.orEmpty(),
                        authorAvatarUrl = detail?.user?.profile_image_urls?.best(),
                        chapters = detail?.series_work_count ?: 0,
                        isWatchlisted = watchlistState.isOn,
                        isWatchlisting = watchlistState.inFlight,
                        onToggleWatchlist = viewModel::toggleWatchlist,
                        onOpenIllust = onOpenIllust,
                        onOpenUser = onOpenUser,
                    )
                },
            )
        }
    }
}
