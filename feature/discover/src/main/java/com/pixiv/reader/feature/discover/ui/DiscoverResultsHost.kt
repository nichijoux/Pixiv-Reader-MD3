package com.pixiv.reader.feature.discover.ui

import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.card.NovelCard
import com.pixiv.reader.core.ui.component.card.CreatorProfileCard
import com.pixiv.reader.core.ui.component.card.toCreatorProfile
import com.pixiv.reader.core.ui.component.grid.fallbackCoverHeight
import com.pixiv.reader.core.ui.component.list.collectAsPagedUiState
import com.pixiv.reader.core.common.model.toCardData
import androidx.compose.foundation.layout.fillMaxWidth
import com.pixiv.reader.feature.bookmark.BookmarkBatchBar
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.layout.WorkDetailState
import com.pixiv.reader.feature.discover.state.DiscoverViewModel
import com.pixiv.reader.feature.discover.state.SavedSearch
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.feature.discover.state.TabLoadPhase

@Composable
internal fun ColumnScope.SearchResultPager(
    viewModel: DiscoverViewModel,
    submittedSearch: SavedSearch?,
    detail: WorkDetailState,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
) {
    val session = viewModel.session
    val searchType by session.type.collectAsStateWithLifecycle()
    val options by viewModel.options.collectAsStateWithLifecycle()
    val savedSearches by viewModel.records.saved.collectAsStateWithLifecycle()
    val isSavedSearch = submittedSearch != null && submittedSearch in savedSearches
    val illustStatus by session.status(SearchType.ILLUST).collectAsStateWithLifecycle()
    val novelStatus by session.status(SearchType.NOVEL).collectAsStateWithLifecycle()
    val searchIllustItems by viewModel.illustPaged.items.collectAsStateWithLifecycle()
    val searchNovelItems by viewModel.novelPaged.items.collectAsStateWithLifecycle()
    val contentFilter = LocalContentFilter.current
    val visibleIds = remember(searchType, illustStatus, novelStatus, searchIllustItems, searchNovelItems, contentFilter) {
        when {
            searchType == SearchType.ILLUST && illustStatus.phase == TabLoadPhase.READY ->
                searchIllustItems.asSequence().filter { contentFilter.accepts(it) }.map { it.id }.toSet()
            searchType == SearchType.NOVEL && novelStatus.phase == TabLoadPhase.READY ->
                searchNovelItems.asSequence().filter { contentFilter.accepts(it) }.map { it.id }.toSet()
            else -> emptySet()
        }
    }
    LaunchedEffect(detail.selected, visibleIds, searchType) { detail.closeIfMissing(visibleIds) }
    SearchResultsPager(
        session, options, isSavedSearch, viewModel.records::setSaved,
        hasVisible = visibleIds.isNotEmpty(), closeDetail = detail::close,
        selectionBar = { type, selection ->
            BookmarkBatchBar(
                batch = viewModel.batch, selection = selection, visible = visibleIds, saved = null, defaultPrivate = false,
                leave = session::exitSelection,
                onDownload = if (type == SearchType.ILLUST) ({ ids ->
                    viewModel.downloadSelectedIllusts(ids)
                    session.exitSelection()
                }) else null,
            ) { _, ids, _ ->
                viewModel.batchBookmarkSelected(type, ids) { remaining ->
                    if (session.selection.value === selection) {
                        if (remaining.isEmpty()) session.exitSelection() else selection.keys = remaining
                    }
                }
            }
        },
    ) { type, current, selection ->
        when (type) {
            SearchType.ILLUST -> SearchResultList(
                session, type, viewModel.illustPaged.collectAsPagedUiState(current), { it.id }, selection,
                itemFilter = if (contentFilter.isActive) ({ contentFilter.accepts(it) }) else null,
            ) { item, visible, modifier, selected, toggle ->
                IllustCard(
                    item, { onOpenIllust(item.id) }, modifier.fillMaxWidth(), fallbackCoverHeight(item.id),
                    onOpenAuthor = { item.user?.id?.let(onOpenUser) }, onTagClick = { session.submit(it) },
                    onToggleFavorite = { viewModel.toggleIllustFavorite(item.id, it) }, browseItems = { visible },
                    selectionMode = selection != null, selected = selected, onToggleSelect = toggle,
                )
            }
            SearchType.NOVEL -> SearchResultList(
                session, type, viewModel.novelPaged.collectAsPagedUiState(current), { it.id }, selection,
                itemFilter = if (contentFilter.isActive) ({ contentFilter.accepts(it) }) else null,
            ) { book, _, modifier, selected, toggle ->
                NovelCard(
                    book.toCardData(), { onOpenNovel(book.id) }, { book.user?.id?.let(onOpenUser) },
                    onToggleFavorite = { viewModel.toggleNovelFavorite(book.id, it) }, onTagClick = { session.submit(it) },
                    onSeriesClick = onOpenSeries, modifier = modifier, selectionMode = selection != null, selected = selected, onToggleSelect = toggle,
                )
            }
            SearchType.USER -> SearchResultList(
                session, type, viewModel.userPaged.collectAsPagedUiState(current), { it.user?.id ?: 0L }, null,
            ) { person, _, _, _, _ ->
                CreatorProfileCard(
                    profile = person.toCreatorProfile(),
                    onToggleFollow = { followed -> person.user?.id?.let { viewModel.toggleFollowUser(it, followed) } },
                    onClick = { person.user?.id?.let(onOpenUser) },
                )
            }
        }
    }
}
