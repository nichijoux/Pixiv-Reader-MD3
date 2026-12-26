package com.pixiv.reader.core.ui.component.grid

import com.pixiv.reader.feature.user.ui.WorkFeed
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.list.PagedUiState

@Composable
fun IllustWaterfallGrid(
    illusts: List<Illust>,
    onItemClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    modifier: Modifier = Modifier,
    onToggleFavorite: ((Long, Boolean) -> Unit)? = null,
    onOpenUser: ((Long) -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
    pinchToToggleCompactCard: Boolean = false,
    onBookmarkUnknown: ((Long) -> Unit)? = null,
) {
    val contentFilter = LocalContentFilter.current
    WorkFeed(
        page = PagedUiState(illusts, false, isLoadingMore, hasMore, null), key = Illust::id, images = true,
        contentType = { if (it.isGif()) "ugoira" else "illust" },
        modifier = modifier, pinch = pinchToToggleCompactCard, onLoadMore = onLoadMore,
        filterKey = contentFilter, visible = if (contentFilter.isActive) contentFilter::accepts else null,
    ) { item, rows, _ ->
        GridIllustCard(item, rows, onItemClick, onToggleFavorite, onOpenUser, onTagClick, onBookmarkUnknown = onBookmarkUnknown)
    }
}

@Composable
fun GridIllustCard(
    illust: Illust,
    visible: List<Illust>,
    onItemClick: (Long) -> Unit,
    onToggleFavorite: ((Long, Boolean) -> Unit)?,
    onOpenUser: ((Long) -> Unit)?,
    onTagClick: ((String) -> Unit)?,
    ugoiraLoader: UgoiraLoader? = null,
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onToggleSelect: ((Long) -> Unit)? = null,
    onBookmarkUnknown: ((Long) -> Unit)? = null,
) {
    IllustCard(
        illust, { onItemClick(illust.id) }, Modifier.fillMaxWidth(), fallbackCoverHeight(illust.id),
        onToggleFavorite = onToggleFavorite?.let { cb -> { fav -> cb(illust.id, fav) } },
        onBookmarkUnknown = onBookmarkUnknown?.let { cb -> { cb(illust.id) } },
        onOpenAuthor = { onOpenUser?.let { open -> illust.user?.id?.let(open) } },
        onTagClick = onTagClick, ugoiraLoader = ugoiraLoader, browseItems = { visible },
        selectionMode = selectionMode, selected = illust.id in selectedIds,
        onToggleSelect = onToggleSelect?.let { cb -> { cb(illust.id) } },
    )
}
