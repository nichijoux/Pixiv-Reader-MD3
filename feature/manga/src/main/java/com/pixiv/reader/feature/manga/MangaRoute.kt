package com.pixiv.reader.feature.manga

import com.pixiv.reader.core.ui.component.card.illustCards
import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.core.ui.component.actions.LocalFeedFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.ui.component.grid.MangaChannels
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.comment.ui.IllustDetailWithCommentsPane
import com.pixiv.reader.core.ui.component.layout.rememberWorkDetailState

/**
 * 漫画 Tab：左上角切换漫画 / 插画 / 动图三流，各自独立分页 + 下拉刷新。
 */
@Composable
fun MangaRoute(
    pages: PageActions,
    reselectKey: Int = 0,
    onSearchTag: (String) -> Unit = {},
    viewModel: MangaViewModel = hiltViewModel(),
) {
    val tab by viewModel.tab.collectAsStateWithLifecycle()
    val pane = rememberWorkDetailState(tab)

    val filter = LocalFeedFilter.current.content
    MangaChannels<Illust>(
        pane = pane, tab = tab, channels = viewModel.channels,
        cards = illustCards(pages, if (tab == MangaContentType.UGOIRA) viewModel.ugoiraLoader else null),
        searchTag = onSearchTag, observe = { it.collectAsStateWithLifecycle().value },
        reselect = reselectKey,
        filterKey = filter, visible = if (filter.isActive) filter::accepts else null,
        favorite = viewModel::toggleFavorite,
        detail = {
            pane.Content { target ->
                IllustDetailWithCommentsPane(
                    selectedId = target.id,
                    placeholder = stringResource(R.string.manga_ranking_preview_placeholder),
                    pages = pages,
                    onSearchTag = onSearchTag,
                )
            }
        },
    )
}
