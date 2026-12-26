package com.pixiv.reader.core.ui.component.detail

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.layout.DetailActionOverlay
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.core.ui.component.text.CaptionLayout
import com.pixiv.reader.shared.Work

@Composable
fun <T> ArtworkContent(
    id: Long,
    loaded: Boolean,
    animated: Boolean,
    hasPager: Boolean,
    seed: HeroSeed?,
    strings: IllustDetailStrings,
    paging: IllustDetailPagingState,
    related: PagedUiState<T>,
    relatedId: (T) -> Long,
    isAnimated: (T) -> Boolean,
    onRetryRelated: () -> Unit,
    onLoadMoreRelated: () -> Unit,
    inline: Boolean,
    bookmarked: Boolean,
    bookmarking: Boolean,
    privateOnly: Boolean,
    watch: ToggleUiState,
    onWatch: (() -> Unit)?,
    onBookmark: () -> Unit,
    onEdit: (() -> Unit)?,
    onDownload: () -> Unit,
    onOpenViewer: (Int) -> Unit,
    onComments: () -> Unit,
    modifier: Modifier = Modifier,
    hiddenCount: Int = 0,
    padding: Dp = 0.dp,
    pager: @Composable (doubleTap: (() -> Unit)?) -> Unit,
    info: @Composable (List<DetailBottomAction>) -> Unit,
    card: @Composable (T, Modifier) -> Unit,
) {
    val actions = if (inline && loaded) illustDetailActions(
        isBookmarked = bookmarked, isBookmarking = bookmarking, isPrivateBookmark = privateOnly,
        favoriteScale = rememberFavoriteBounceScale(id, bookmarked),
        seriesWatchlistState = watch, onToggleWatchlist = onWatch,
        onToggleBookmark = onBookmark, onBookmarkLongClick = onEdit,
        onFullscreen = { onOpenViewer(if (animated) 0 else paging.currentPage) },
        onDownload = onDownload, onOpenComments = onComments, paneStrings = strings,
    ) else emptyList()
    DetailActionOverlay(actions, modifier, scrollKey = id) { actionPadding ->
        IllustDetailGrid(
            currentIllustId = id, strings = strings, hasPager = hasPager,
            canShowRelated = loaded || related.items.isNotEmpty(),
            filteredRelated = related.items, hiddenCount = hiddenCount, relatedId = relatedId, animated = isAnimated,
            relatedIsLoading = related.isLoading, relatedIsLoadingMore = related.isLoadingMore,
            relatedHasMore = related.hasMore, relatedError = related.error,
            onLoadMoreRelated = onLoadMoreRelated, onRetryRelated = onRetryRelated,
            gridState = paging.gridState, bottomContentPadding = padding + actionPadding,
            pager = {
                val enabled = loaded && LocalIllustDisplayConfig.current.doubleTapBookmark
                pager(if (enabled) ({ if (!bookmarked && !bookmarking) onBookmark() }) else null)
            },
            info = {
                if (loaded) info(actions) else IllustInfoSkeleton(title = seed?.title, author = seed?.author)
            },
            card = card,
        )
    }
}

@Composable
fun ArtworkInfo(
    work: Work,
    strings: IllustDetailStrings,
    count: (Int) -> String,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    followed: Boolean,
    following: Boolean,
    onFollow: () -> Unit,
    actions: List<DetailBottomAction>,
    expandable: Boolean,
    onOpenIllust: (Long) -> Unit,
    onOpenNovel: (Long) -> Unit,
    onOpenBookmarkUsers: (() -> Unit)?,
    onOpenUrl: ((String) -> Unit)? = null,
    extra: @Composable () -> Unit = {},
) {
    val author = work.creator
    IllustInfoLayout(
        illustId = work.id, title = work.title, authorId = author.id.takeIf { it > 0L },
        authorName = author.name, avatarUrl = author.avatar, views = count(work.views),
        bookmarks = count(work.favorites), pageCount = work.pageCount, allTags = work.tags,
        strings = strings, onOpenUser = onOpenUser, onSearchTag = onSearchTag,
        isAuthorFollowed = followed, isAuthorFollowing = following, onToggleFollowAuthor = onFollow,
        paneActions = actions, onOpenBookmarkUsers = onOpenBookmarkUsers?.takeIf { work.favorites > 0 },
    ) {
        val caption = work.captionHtml ?: work.caption
        if (caption.isNotBlank()) CaptionLayout(
            work.key, caption, expandable, MaterialTheme.typography.bodyMedium,
            strings.expand, strings.collapse, onOpenIllust, onOpenNovel, onOpenUser, onOpenUrl,
        )
        extra()
    }
}
