package com.pixiv.reader.core.ui.component.detail

import com.pixiv.reader.core.ui.component.text.LocalCaptionLinks
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.parse.ImageReverseSearch
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.common.model.cardCoverUrl
import com.pixiv.reader.core.common.config.coverAspectRatio
import com.pixiv.reader.core.ui.component.layout.DetailActionOverlay

/** 通用以图搜图菜单项（SauceNAO / Ascii2D），供作品详情与全屏查看器复用。 */
@Composable
fun ReverseSearchMenuItems(
    imageUrl: String?,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
) {
    if (imageUrl.isNullOrBlank()) return
    val context = LocalContext.current
    ReverseSearchItems(
        ImageReverseSearch.saucenaoUrl(imageUrl), ImageReverseSearch.ascii2dUrl(imageUrl), onDismiss, enabled,
    ) { targetUrl ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))) }
    }
}

class IllustDetailPagingState internal constructor(
    internal val pagerState: PagerState,
    internal val gridState: LazyStaggeredGridState,
) {
    val currentPage: Int get() = pagerState.currentPage

    fun jumpToPage(page: Int) {
        if (page !in 0 until pagerState.pageCount) return
        pagerState.requestScrollToPage(page)
        if (gridState.firstVisibleItemIndex != 0 || gridState.firstVisibleItemScrollOffset != 0) {
            gridState.requestScrollToItem(0)
        }
    }
}

@Composable
fun rememberIllustDetailPagingState(pageCount: Int): IllustDetailPagingState {
    val pagerState = rememberPagerState(pageCount = { pageCount.coerceAtLeast(1) })
    val gridState = rememberLazyStaggeredGridState()
    return remember(pagerState, gridState) { IllustDetailPagingState(pagerState, gridState) }
}

/**
 * 传入 [seed] 时即使 [pages] 为空也先渲染 pager 占位，确保 hero 共享元素自进入详情起由单一容器独占；
 * 需同时传 [heroIllustId] 在 [illust] 到达前锚定共享元素 key。
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IllustDetailContent(
    illust: Illust?,
    pages: List<IllustPageInfo>,
    ugoiraState: UgoiraState,
    relatedItems: List<Illust>,
    modifier: Modifier = Modifier,
    strings: IllustDetailStrings = defaultIllustDetailStrings(),
    onPageChange: (Int) -> Unit = {},
    onOpenViewer: (Int) -> Unit,
    onOpenUser: (Long) -> Unit,
    onOpenIllust: (Long) -> Unit,
    onSearchTag: (String) -> Unit,
    isAuthorFollowed: Boolean,
    isAuthorFollowing: Boolean,
    onToggleFollowAuthor: () -> Unit,
    isBookmarked: Boolean,
    isBookmarking: Boolean,
    onToggleBookmark: () -> Unit,
    onBookmarkLongClick: (() -> Unit)? = null,
    onDownload: () -> Unit,
    onOpenComments: () -> Unit,
    expandableIntro: Boolean = true,
    showPaneActions: Boolean = true,
    isPrivateBookmark: Boolean = false,
    seriesWatchlistState: ToggleUiState = ToggleUiState.OFF,
    onToggleWatchlist: (() -> Unit)? = null,
    onOpenNovel: (Long) -> Unit = LocalCaptionLinks.current.openNovel,
    seed: HeroSeed? = null,
    heroIllustId: Long? = null,
    bottomContentPadding: Dp = 0.dp,
    relatedIsLoading: Boolean = false,
    relatedIsLoadingMore: Boolean = false,
    relatedHasMore: Boolean = false,
    relatedError: String? = null,
    onLoadMoreRelated: () -> Unit = {},
    onRetryRelated: () -> Unit = {},
    onToggleRelatedFavorite: ((Long, Boolean) -> Unit)? = null,
    onOpenBookmarkUsers: (() -> Unit)? = null,
    pagingState: IllustDetailPagingState? = null,
) {
    val currentIllustId = illust?.id ?: heroIllustId ?: 0L
    val contentFilter = LocalContentFilter.current
    // 过滤当前作品自身与全局内容过滤规则（R-18 / AI），防止后端偶发回传同 ID 导致 SharedTransition 同 key 冲突
    val filteredRelated = remember(relatedItems, currentIllustId, contentFilter) {
        relatedItems.filter { item ->
            (currentIllustId <= 0L || item.id != currentIllustId) && contentFilter.accepts(item)
        }
    }
    val paging = pagingState ?: rememberIllustDetailPagingState(pages.size)
    val paneActions = if (showPaneActions && illust != null) {
        illustDetailActions(
            isBookmarked = isBookmarked,
            isBookmarking = isBookmarking,
            isPrivateBookmark = isPrivateBookmark,
            favoriteScale = rememberFavoriteBounceScale(currentIllustId, isBookmarked),
            seriesWatchlistState = seriesWatchlistState,
            onToggleWatchlist = onToggleWatchlist?.takeIf { (illust.series?.id ?: 0L) > 0L },
            onToggleBookmark = onToggleBookmark,
            onBookmarkLongClick = onBookmarkLongClick,
            onFullscreen = { onOpenViewer(if (illust.isGif()) 0 else paging.currentPage) },
            onDownload = onDownload,
            onOpenComments = onOpenComments,
            paneStrings = strings,
        )
    } else emptyList()
    DetailActionOverlay(paneActions, modifier) { actionPadding ->
        IllustDetailGrid(
            currentIllustId = currentIllustId,
            strings = strings,
            hasPager = pages.isNotEmpty() || seed != null,
            canShowRelated = illust != null || filteredRelated.isNotEmpty(),
            filteredRelated = filteredRelated,
            hiddenCount = if (contentFilter.isActive) relatedItems.size else 0,
            relatedId = { it.id },
            animated = { it.isGif() },
            relatedIsLoading = relatedIsLoading,
            relatedIsLoadingMore = relatedIsLoadingMore,
            relatedHasMore = relatedHasMore,
            relatedError = relatedError,
            onLoadMoreRelated = onLoadMoreRelated,
            onRetryRelated = onRetryRelated,
            gridState = paging.gridState,
            bottomContentPadding = bottomContentPadding + actionPadding,
            pager = {
                val displayConfig = LocalIllustDisplayConfig.current
                IllustPagePager(
                    pages = pages,
                    ugoiraState = ugoiraState,
                    onPageChange = onPageChange,
                    onOpenViewer = onOpenViewer,
                    strings = strings,
                    illustId = illust?.id ?: heroIllustId,
                    placeholderUrl = illust?.cardCoverUrl(displayConfig.thumbQuality),
                    // 用 illust 宽高兜底首页比例，避免 pages 补齐尺寸前落到 1.5f 导致接棒跳变
                    fallbackRatio = illust?.let { coverAspectRatio(it.width, it.height) },
                    seed = seed,
                    state = paging.pagerState,
                    onDoubleTapFavorite = if (illust != null && displayConfig.doubleTapBookmark) {
                        { if (!isBookmarked && !isBookmarking) onToggleBookmark() }
                    } else {
                        null
                    },
                )
            },
            info = {
                if (illust == null) {
                    IllustInfoSkeleton(title = seed?.title, author = seed?.author)
                } else {
                    IllustInfoSection(
                        illust = illust,
                        strings = strings,
                        onOpenUser = onOpenUser,
                        onOpenIllust = onOpenIllust,
                        onSearchTag = onSearchTag,
                        isAuthorFollowed = isAuthorFollowed,
                        isAuthorFollowing = isAuthorFollowing,
                        onToggleFollowAuthor = onToggleFollowAuthor,
                        paneActions = paneActions,
                        expandableIntro = expandableIntro,
                        onOpenNovel = onOpenNovel,
                        onOpenBookmarkUsers = onOpenBookmarkUsers,
                    )
                }
            },
            card = { related, cardModifier ->
                IllustCard(
                    illust = related,
                    onClick = { onOpenIllust(related.id) },
                    browseItems = { filteredRelated },
                    onToggleFavorite = onToggleRelatedFavorite?.let { cb ->
                        { fav -> cb(related.id, fav) }
                    },
                    onOpenAuthor = { related.user?.id?.let(onOpenUser) },
                    modifier = cardModifier,
                )
            },
        )
    }
}
