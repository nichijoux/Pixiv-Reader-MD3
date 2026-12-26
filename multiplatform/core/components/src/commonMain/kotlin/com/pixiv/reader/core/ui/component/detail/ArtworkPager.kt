package com.pixiv.reader.core.ui.component.detail

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import com.pixiv.reader.core.common.config.coverAspectRatio
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.image.ImagePageId
import com.pixiv.reader.core.ui.component.image.PageMeasurements
import com.pixiv.reader.shared.design.ArtworkImage as PixivImage
import com.pixiv.reader.core.ui.component.image.ViewerRetry

class IllustDetailPagingState(
    val pagerState: PagerState,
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

private sealed interface PageImageState {
    data object Loading : PageImageState

    data object Loaded : PageImageState

    data object Failed : PageImageState
}

// 种子与真图复用同一 Hero 容器，避免加载完成后重复播放转场。
@Composable
fun ArtworkPager(
    pages: List<IllustPageInfo>,
    onPageChange: (Int) -> Unit,
    onOpenViewer: (Int) -> Unit,
    loadingAnimation: Boolean,
    playingAnimation: Boolean,
    image: @Composable (String?, (Int, Int) -> Unit, () -> Unit) -> Unit,
    animation: @Composable (Dp) -> Unit,
    gestures: Modifier = Modifier,
    strings: IllustDetailStrings,
    illustId: Long? = null,
    placeholderUrl: String? = null,
    fallbackRatio: Float? = null,
    seed: HeroSeed? = null,
    state: PagerState? = null,
    onDoubleTapFavorite: (() -> Unit)? = null,
) {
    val useOriginalDetail = LocalIllustDisplayConfig.current.shouldUseOriginalDetail()
    fun pageImageUrl(page: IllustPageInfo?) = page?.image(useOriginalDetail)
    val placeholderOnly = pages.isEmpty() && seed != null
    val placeholderRatio = seed?.aspectRatio ?: fallbackRatio ?: 1.5f
    val pagerState = state ?: rememberPagerState(
        pageCount = { if (pages.isEmpty() && seed != null) 1 else pages.size },
    )
    val currentPage = pagerState.currentPage
    LaunchedEffect(currentPage) { onPageChange(currentPage) }

    val page0PreviewUrl = placeholderUrl?.takeIf { it.isNotBlank() }
        ?: seed?.coverUrl?.takeIf { it.isNotBlank() }
    var page0PreviewLoaded by remember(page0PreviewUrl) { mutableStateOf(false) }
    val hasSeedPreview = !seed?.coverUrl.isNullOrBlank()
    val hasVisiblePreview = currentPage == 0 && (page0PreviewLoaded || hasSeedPreview)

    val current = pages.getOrNull(currentPage)
    val measurements = remember(illustId) { PageMeasurements() }
    val identity = ImagePageId(illustId ?: 0, currentPage, pageImageUrl(current))
    // 内存命中可同步回调，切页时也要同步换掉旧状态。
    var imageState by remember(identity) { mutableStateOf<PageImageState>(PageImageState.Loading) }
    var retryKey by remember(identity) { mutableIntStateOf(0) }
    fun retry() {
        imageState = PageImageState.Loading
        retryKey++
    }

    val webRatio = current?.let { coverAspectRatio(it.width, it.height) }
    val effectiveRatio = if (placeholderOnly) {
        placeholderRatio
    } else {
        measurements.ratio(identity, webRatio, fallbackRatio ?: 1.5f)
    }
    // 整页大图未就绪前维持 surface 底色避免 Hero 接棒与加载期闪黑边，就绪后切黑底压 letterbox
    val containerColor = if (placeholderOnly || imageState is PageImageState.Loading) {
        MaterialTheme.colorScheme.surface
    } else {
        Color.Black
    }

    @Composable
    fun PreviewUnderlay() {
        if (page0PreviewUrl != null) image(page0PreviewUrl, { _, _ -> page0PreviewLoaded = true }, {})
    }

    IllustPagerFrame(
        illustId = illustId,
        pager = pagerState,
        effectiveRatio = effectiveRatio,
        containerColor = containerColor,
        placeholderOnly = placeholderOnly,
        isPageImageLoading = imageState is PageImageState.Loading,
        hasVisiblePreview = hasVisiblePreview,
        isUgoiraLoading = currentPage == 0 && loadingAnimation,
        strings = strings,
        onOpenViewer = onOpenViewer,
        onDoubleTapFavorite = onDoubleTapFavorite,
        pagerModifier = gestures,
        heroModifier = if (illustId != null) Modifier.heroBoundsModifier(illustCoverKey(illustId)) else Modifier,
        placeholder = { PreviewUnderlay() },
    ) { index, pagerMaxWidth ->
        val p = pages.getOrNull(index) ?: return@IllustPagerFrame
        val targetUrl = pageImageUrl(p)
        if (index == currentPage) {
            Box {
                // 仅第 1 页用已缓存的 medium 封面垫底，大图就绪前无空窗且避免多 P 后续页闪出封面图
                if (index == 0) PreviewUnderlay()
                key(identity, retryKey) {
                    image(targetUrl, { width, height ->
                        measurements.record(identity, width, height)
                        imageState = PageImageState.Loaded
                    }, { imageState = PageImageState.Failed })
                }
                if (imageState is PageImageState.Failed && !playingAnimation) {
                    ViewerRetry(onRetry = ::retry, overlayLabel = strings.loadRetry)
                }
                if (index == 0) animation(pagerMaxWidth)
            }
        } else {
            PixivImage(
                url = targetUrl,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit,
            )
        }
    }
}
