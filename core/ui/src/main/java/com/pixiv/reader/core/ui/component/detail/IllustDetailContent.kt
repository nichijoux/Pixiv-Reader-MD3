package com.pixiv.reader.core.ui.component.detail

import com.pixiv.reader.core.ui.component.list.PagedUiState
import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.ui.component.text.LocalCaptionLinks
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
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
import com.pixiv.reader.core.network.ugoira.UgoiraFrame
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.common.model.cardCoverUrl
import com.pixiv.reader.core.common.config.coverAspectRatio

/** 通用以图搜图菜单项（SauceNAO / Ascii2D），供作品详情与全屏查看器复用。 */
@Composable
fun ReverseSearchMenuItems(
    imageUrl: String?,
    onDismiss: () -> Unit,
    enabled: Boolean = true,
) {
    val context = LocalContext.current
    ReverseSearchItems(
        imageUrl, { ImageReverseSearch.saucenaoUrl(it) to ImageReverseSearch.ascii2dUrl(it) }, onDismiss, enabled,
    ) { targetUrl ->
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))) }
    }
}

/**
 * 传入 [seed] 时即使 [pages] 为空也先渲染 pager 占位，确保 hero 共享元素自进入详情起由单一容器独占；
 * 需同时传 [heroIllustId] 在 [illust] 到达前锚定共享元素 key。
 */
@Composable
fun IllustDetailContent(
    illust: Illust?,
    pages: List<IllustPageInfo>,
    ugoiraState: UgoiraState<List<UgoiraFrame>>,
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
    projected: Work? = null,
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
    ArtworkContent(
        id = currentIllustId, loaded = illust != null, animated = illust?.isGif() == true,
        hasPager = pages.isNotEmpty() || seed != null, seed = seed, strings = strings, paging = paging,
        related = PagedUiState(filteredRelated, relatedIsLoading, relatedIsLoadingMore, relatedHasMore, relatedError),
        relatedId = Illust::id, isAnimated = Illust::isGif, onRetryRelated = onRetryRelated,
        onLoadMoreRelated = onLoadMoreRelated, inline = showPaneActions,
        bookmarked = isBookmarked, bookmarking = isBookmarking, privateOnly = isPrivateBookmark,
        watch = seriesWatchlistState, onWatch = onToggleWatchlist?.takeIf { (illust?.series?.id ?: 0L) > 0L },
        onBookmark = onToggleBookmark, onEdit = onBookmarkLongClick, onDownload = onDownload,
        onOpenViewer = onOpenViewer, onComments = onOpenComments, modifier = modifier,
        hiddenCount = if (contentFilter.isActive) relatedItems.size else 0, padding = bottomContentPadding,
        pager = { doubleTap ->
            IllustPagePager(
                pages = pages, ugoiraState = ugoiraState, onPageChange = onPageChange, onOpenViewer = onOpenViewer,
                strings = strings, illustId = illust?.id ?: heroIllustId, seed = seed, state = paging.pagerState,
                placeholderUrl = illust?.cardCoverUrl(LocalIllustDisplayConfig.current.thumbQuality),
                fallbackRatio = illust?.let { coverAspectRatio(it.width, it.height) },
                onDoubleTapFavorite = doubleTap,
            )
        },
        info = { actions ->
            IllustInfoSection(
                illust, strings, onOpenUser, onSearchTag, isAuthorFollowed, isAuthorFollowing, onToggleFollowAuthor,
                actions, expandableIntro, onOpenIllust, onOpenNovel, onOpenBookmarkUsers, projected,
            )
        },
        card = { related, cardModifier ->
            IllustCard(
                illust = related, onClick = { onOpenIllust(related.id) }, browseItems = { filteredRelated },
                onToggleFavorite = onToggleRelatedFavorite?.let { cb -> { fav -> cb(related.id, fav) } },
                onOpenAuthor = { related.user?.id?.let(onOpenUser) }, modifier = cardModifier,
            )
        },
    )
}
