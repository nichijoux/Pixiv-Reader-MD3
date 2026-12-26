package com.pixiv.reader.core.ui.component.detail

import androidx.compose.runtime.remember
import com.pixiv.reader.core.common.config.coverAspectRatio
import com.pixiv.reader.core.common.model.PageSnapshot
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.detail.state.DetailSnapshot
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.component.text.LocalCaptionLinks
import com.pixiv.reader.shared.Kind
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.layout.DetailActionOverlay
import com.pixiv.reader.core.ui.component.layout.DetailBottomAction
import com.pixiv.reader.core.ui.component.text.CaptionLayout
import com.pixiv.reader.shared.Work

@Composable
fun <T : Any> ArtworkContent(
    state: DetailSnapshot<T>,
    controls: DetailControls,
    seed: HeroSeed?,
    strings: IllustDetailStrings,
    related: PageSnapshot<T>,
    relatedId: (T) -> Long,
    isAnimated: (T) -> Boolean,
    onRetryRelated: () -> Unit,
    onLoadMoreRelated: () -> Unit,
    onRetry: () -> Unit,
    onDownload: () -> Unit,
    onOpenViewer: (Int) -> Unit,
    onComments: () -> Unit,
    onOpenUser: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onOpenBookmarkUsers: (() -> Unit)?,
    count: (Int) -> String,
    inline: Boolean,
    paging: IllustDetailPagingState,
    padding: Dp,
    image: @Composable (String?, (Int, Int) -> Unit, () -> Unit) -> Unit,
    animation: (@Composable (Dp) -> Unit)?,
    work: Work? = state.work,
    placeholder: String? = work?.cover,
    error: String? = null,
    relatedError: String? = related.error,
    visible: ((T) -> Boolean)? = null,
    gestures: Modifier = Modifier,
    onOpenNovel: (Long) -> Unit = LocalCaptionLinks.current.openNovel,
    onOpenUrl: ((String) -> Unit)? = null,
    extra: @Composable () -> Unit = {},
    card: @Composable (T, List<T>, Modifier) -> Unit,
) {
    val id = state.id
    val loaded = state.work != null
    if (!loaded) {
        if (state.error != null) {
            ErrorBox(error ?: strings.loadRetry, onRetry)
            return
        }
        if (seed == null) {
            IllustDetailSkeleton()
            return
        }
    }
    // 宿主切换目标或过滤条件的首帧可能仍持有旧页，不能给当前作品注册第二个 Hero。
    val rows = remember(related.items, id, loaded, visible) {
        if (!loaded) emptyList() else related.items.filter { relatedId(it) != id && visible?.invoke(it) != false }
    }
    val animated = work?.kind == Kind.UGOIRA
    val actions = if (inline && loaded) illustDetailActions(
        isBookmarked = controls.bookmarked, isBookmarking = controls.bookmarking, isPrivateBookmark = controls.privateOnly,
        favoriteScale = rememberFavoriteBounceScale(id, controls.bookmarked),
        seriesWatchlistState = controls.watch, onToggleWatchlist = controls.toggleWatch.takeIf { (work?.seriesId ?: 0L) > 0L },
        onToggleBookmark = controls.bookmark, onBookmarkLongClick = controls.edit,
        onFullscreen = { onOpenViewer(if (animated) 0 else paging.currentPage) },
        onDownload = onDownload, onOpenComments = onComments, paneStrings = strings,
    ) else emptyList()
    DetailActionOverlay(actions, Modifier, scrollKey = id) { actionPadding ->
        IllustDetailGrid(
            currentIllustId = id, strings = strings, hasPager = seed != null || state.pages.isNotEmpty(),
            canShowRelated = loaded, filteredRelated = rows,
            hiddenCount = if (visible != null && loaded) related.items.size else 0,
            relatedId = relatedId, animated = isAnimated,
            relatedIsLoading = loaded && related.loading, relatedIsLoadingMore = loaded && related.appending,
            relatedHasMore = loaded && related.cursor != null, relatedError = relatedError.takeIf { loaded },
            onLoadMoreRelated = onLoadMoreRelated, onRetryRelated = onRetryRelated,
            gridState = paging.gridState, bottomContentPadding = padding + actionPadding,
            pager = {
                val enabled = loaded && LocalIllustDisplayConfig.current.doubleTapBookmark
                ArtworkPager(
                    pages = state.pages, pagerState = paging.pagerState, illustId = id,
                    onOpenViewer = onOpenViewer, strings = strings, placeholderUrl = placeholder, seed = seed,
                    fallbackRatio = work?.let { coverAspectRatio(it.width, it.height) },
                    gestures = gestures, image = image,
                    animation = if (animated && loaded) animation else null,
                    onDoubleTapFavorite = if (!enabled) null else ({
                        if (!controls.bookmarked && !controls.bookmarking) controls.bookmark()
                    }),
                )
            },
            info = {
                if (loaded && work != null) ArtworkInfo(
                    work, strings, count, onOpenUser, onSearchTag, controls.followed, controls.following,
                    controls.follow, actions, inline || currentWindowSizeClass() == WindowSizeClass.Compact,
                    onOpenIllust, onOpenNovel, onOpenBookmarkUsers, onOpenUrl, extra,
                ) else IllustInfoSkeleton(title = seed?.title, author = seed?.author)
            },
            card = { item, modifier -> card(item, rows, modifier) },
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
    onOpenIllust: (Long) -> Unit = LocalCaptionLinks.current.openIllust,
    onOpenNovel: (Long) -> Unit = LocalCaptionLinks.current.openNovel,
    onOpenBookmarkUsers: (() -> Unit)? = null,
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
