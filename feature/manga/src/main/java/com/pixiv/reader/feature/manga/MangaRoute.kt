package com.pixiv.reader.feature.manga

import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.grid.GridIllustCard
import com.pixiv.reader.core.ui.component.list.FeedPage
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.ui.component.grid.MangaChannels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue

import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.ui.component.layout.WorkPaneKind
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState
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
    val pane = rememberWorkDetailState(tab)

    val filter = LocalContentFilter.current
    MangaChannels<Illust>(
        selected = pane.selected, onClose = pane::close, tab = tab, onSelect = viewModel::selectTab,
        watchlist = onOpenWatchlist, mangaRanking = onOpenMangaRanking, illustRanking = onOpenIllustRanking,
        feed = {
            FeedPage(viewModel.pagedFor(tab).collectAsPagedUiState(),
                { viewModel.load(tab) }, { viewModel.loadMore(tab) }, tab in refreshing)
        },
        refresh = { viewModel.load(tab, refresh = true) }, id = Illust::id, reselect = reselectKey,
        filterKey = filter, visible = if (filter.isActive) filter::accepts else null,
        card = { item, items, dual ->
            GridIllustCard(item, items, { pane.open(it, WorkPaneKind.ILLUST, dual, onOpenIllust) },
                viewModel::toggleIllustFavorite, onOpenUser, onSearchTag,
                ugoiraLoader = if (tab == MangaContentType.UGOIRA) viewModel.ugoiraLoader else null)
        },
        detail = {
            pane.Content { target ->
                IllustDetailWithCommentsPane(
                    selectedId = target.id,
                    placeholder = stringResource(R.string.manga_ranking_preview_placeholder),
                    onOpenUser = onOpenUser,
                    onOpenViewer = onOpenViewer,
                    onSearchTag = onSearchTag,
                )
            }
        },
    )
}
