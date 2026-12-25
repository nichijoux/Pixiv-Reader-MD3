package com.pixiv.reader.feature.manga

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.grid.IllustWaterfallGrid
import com.pixiv.reader.core.ui.component.grid.IllustrationFeed
import com.pixiv.reader.core.ui.component.layout.ListDetailScaffold
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState

/**
 * 漫画 Tab：左上角切换漫画 / 插画 / 动图三流，各自独立分页 + 下拉刷新。
 */
@Composable
fun MangaRoute(
    reselectKey: Int = 0,
    onSearchTag: (String) -> Unit = {},
    onOpenIllust: (Long) -> Unit,
    onOpenMangaRanking: () -> Unit,
    onOpenIllustRanking: () -> Unit,
    onOpenWatchlist: () -> Unit = {},
    onOpenUser: (Long) -> Unit,
    onOpenViewer: (Long, Int) -> Unit,
    viewModel: MangaViewModel = hiltViewModel(),
) {
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshingTabs.collectAsStateWithLifecycle()
    val isRefreshing = tab in refreshing
    val positions = rememberSaveableStateHolder()
    // 平板详情 pane 的选中 id；手机端不启用恒为 null
    var selectedIllustId by rememberSaveable(tab) { mutableStateOf<Long?>(null) }

    ListDetailScaffold(
        selected = selectedIllustId,
        onClose = { selectedIllustId = null },
        topBar = {
            MangaTopBar(
                tab, viewModel::selectTab, onOpenWatchlist, onOpenMangaRanking, onOpenIllustRanking,
                modifier = Modifier.heroReturnChrome(),
            )
        },
        listContent = { detailPaneEnabled ->
            // 切换漫画、插画或动图时，分别管理滚动位置和预取状态。
            positions.SaveableStateProvider(tab.name) {
                val page = viewModel.pagedFor(tab).collectAsPagedUiState()
                IllustrationFeed(
                    loading = page.isLoading || isRefreshing,
                    hasContent = page.items.isNotEmpty() || !page.isLoading && page.hasMore,
                    error = page.error,
                    isRefreshing = isRefreshing,
                    onRefresh = { viewModel.load(tab, refresh = true) },
                    onRetry = { viewModel.load(tab) },
                    mangaTab = tab,
                    onOpenRanking = when (tab) {
                        MangaContentType.MANGA -> onOpenMangaRanking
                        MangaContentType.ILLUST -> onOpenIllustRanking
                        MangaContentType.UGOIRA -> null
                    },
                ) { banner ->
                    IllustWaterfallGrid(
                        illusts = page.items,
                        onItemClick = { id ->
                            if (detailPaneEnabled) selectedIllustId = id else onOpenIllust(id)
                        },
                        onLoadMore = { viewModel.loadMore(tab) },
                        hasMore = page.hasMore,
                        isLoadingMore = page.isLoadingMore,
                        error = page.error,
                        onToggleFavorite = { id, fav -> viewModel.toggleIllustFavorite(id, fav) },
                        onOpenUser = onOpenUser,
                        ugoiraLoader = if (tab == MangaContentType.UGOIRA) viewModel.ugoiraLoader else null,
                        header = banner,
                        onTagClick = onSearchTag,
                        scrollToTopKey = reselectKey,
                        pinchToToggleCompactCard = true,
                    )
                }
            }
        },
        detailPane = {
            IllustDetailWithCommentsPane(
                selectedId = selectedIllustId,
                placeholder = stringResource(R.string.manga_ranking_preview_placeholder),
                onOpenUser = onOpenUser,
                onOpenViewer = onOpenViewer,
                onSearchTag = onSearchTag,
            )
        },
    )
}
