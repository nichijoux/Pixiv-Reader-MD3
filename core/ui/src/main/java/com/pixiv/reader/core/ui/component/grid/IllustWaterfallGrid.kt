package com.pixiv.reader.core.ui.component.grid

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.layout.LocalNavBarBottomPadding
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.theme.Spacing

/**
 * 自适应列数插画瀑布流（[illusts] 需含 width/height 否则封面按回退高度裁切）；
 * [scrollToTopKey] 仅在相对上次组合变化时滚回首项（首次组合不触发）。
 * 自动应用全局内容过滤（[LocalContentFilter]），并在点击进入全屏详情时发布横滑会话。
 */
@Composable
fun IllustWaterfallGrid(
    illusts: List<Illust>,
    onItemClick: (Long) -> Unit,
    onLoadMore: () -> Unit,
    hasMore: Boolean,
    isLoadingMore: Boolean,
    modifier: Modifier = Modifier,
    error: String? = null,
    contentPadding: PaddingValues = PaddingValues(
        start = Spacing.md,
        end = Spacing.md,
        top = Spacing.sm,
        bottom = Spacing.xl + LocalNavBarBottomPadding.current + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
    ),
    minColumnWidth: Dp = 160.dp,
    onToggleFavorite: ((Long, Boolean) -> Unit)? = null,
    onOpenUser: ((Long) -> Unit)? = null,
    onTagClick: ((String) -> Unit)? = null,
    ugoiraLoader: UgoiraLoader? = null,
    header: (@Composable () -> Unit)? = null,
    scrollToTopKey: Int = 0,
    selectionMode: Boolean = false,
    selectedIds: Set<Long> = emptySet(),
    onToggleSelect: ((Long) -> Unit)? = null,
    pinchToToggleCompactCard: Boolean = false,
    onBookmarkUnknown: ((Long) -> Unit)? = null,
) {
    val contentFilter = LocalContentFilter.current
    PagedWaterfallGrid(
        page = PagedUiState(illusts, false, isLoadingMore, hasMore, error),
        key = { it.id },
        contentType = { if (it.isGif()) "ugoira" else "illust" },
        columns = rememberWaterfallGridCells(minColumnWidth),
        contentPadding = contentPadding,
        modifier = modifier,
        pinchEnabled = pinchToToggleCompactCard,
        selecting = selectionMode,
        scrollToTopKey = scrollToTopKey,
        header = header,
        filteredCount = if (contentFilter.isActive) illusts.size else 0,
        filterKey = contentFilter,
        visible = if (contentFilter.isActive) ({ contentFilter.accepts(it) }) else null,
        onLoadMore = onLoadMore,
    ) { illust, visibleIllusts ->
        GridIllustCard(
            illust, visibleIllusts, onItemClick, onToggleFavorite, onOpenUser, onTagClick,
            ugoiraLoader, selectionMode, selectedIds, onToggleSelect, onBookmarkUnknown,
        )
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
