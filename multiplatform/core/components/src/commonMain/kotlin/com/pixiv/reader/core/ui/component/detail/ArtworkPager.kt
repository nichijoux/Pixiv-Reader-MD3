package com.pixiv.reader.core.ui.component.detail

import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import com.pixiv.reader.core.common.config.coverAspectRatio
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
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
    onOpenViewer: (Int) -> Unit,
    imageDescription: String?,
    animation: (@Composable (Dp) -> Unit)?,
    gestures: Modifier = Modifier,
    strings: IllustDetailStrings,
    illustId: Long,
    placeholderUrl: String? = null,
    fallbackRatio: Float? = null,
    seed: HeroSeed? = null,
    pagerState: PagerState,
    onDoubleTapFavorite: (() -> Unit)? = null,
) {
    val useOriginalDetail = LocalIllustDisplayConfig.current.shouldUseOriginalDetail()
    fun pageImageUrl(page: IllustPageInfo?) = page?.image(useOriginalDetail)
    val placeholderOnly = pages.isEmpty() && seed != null
    val placeholderRatio = seed?.aspectRatio ?: fallbackRatio ?: 1.5f
    val currentPage = pagerState.currentPage

    val previewUrl = seed?.coverUrl?.takeIf(String::isNotBlank) ?: placeholderUrl?.takeIf(String::isNotBlank)
    val preview = previewUrl?.let { ImagePageId(illustId, 0, it) }
    val current = pages.getOrNull(currentPage)
    val measurements = remember(illustId) { PageMeasurements() }
    val states = remember(illustId) { mutableStateMapOf<ImagePageId, PageImageState>() }
    val identity = ImagePageId(illustId, currentPage, pageImageUrl(current))
    val imageState = states[identity] ?: PageImageState.Loading
    val hasVisiblePreview = currentPage == 0 && preview != null && when (states[preview]) {
        PageImageState.Loaded -> true
        PageImageState.Failed -> false
        else -> seed != null
    }

    val webRatio = current?.let { coverAspectRatio(it.width, it.height) }
    val effectiveRatio = if (placeholderOnly) {
        placeholderRatio
    } else {
        measurements.ratio(identity, webRatio, fallbackRatio ?: placeholderRatio)
    }
    // 整页大图未就绪前维持 surface 底色避免 Hero 接棒与加载期闪黑边，就绪后切黑底压 letterbox
    val containerColor = if (placeholderOnly || imageState is PageImageState.Loading) {
        MaterialTheme.colorScheme.surface
    } else {
        Color.Black
    }

    @Composable
    fun PageImage(id: ImagePageId, attempt: Int) {
        // 邻页预加载和当前页共用结果，离开翻页缓存后才清理该图的状态。
        DisposableEffect(id) { onDispose { states.remove(id) } }
        key(id, attempt) {
            PixivImage(
                id.source, if (id.index == currentPage) imageDescription else null, Modifier.fillMaxSize(), ContentScale.Fit,
                transparent = true,
                onLoaded = { width, height ->
                    measurements.record(id, width, height)
                    states[id] = PageImageState.Loaded
                },
                onFailed = { states[id] = PageImageState.Failed },
            )
        }
    }

    IllustPagerFrame(
        illustId = illustId,
        pager = pagerState,
        effectiveRatio = effectiveRatio,
        containerColor = containerColor,
        placeholderOnly = placeholderOnly,
        isPageImageLoading = imageState is PageImageState.Loading,
        hasVisiblePreview = hasVisiblePreview,
        isUgoiraLoading = currentPage == 0 && animation != null,
        strings = strings,
        onOpenViewer = onOpenViewer,
        onDoubleTapFavorite = onDoubleTapFavorite,
        pagerModifier = gestures,
        heroModifier = Modifier.heroBoundsModifier(illustCoverKey(illustId)),
    ) { index, pagerMaxWidth ->
        val target = pages.getOrNull(index)?.let { ImagePageId(illustId, index, pageImageUrl(it)) }
        var attempt by remember(target) { mutableIntStateOf(0) }
        Box {
            // 相同地址沿用首帧图片。升级清晰度时，真图就绪后再移除底图，避免透明区域透出缩略图。
            if (index == 0 && preview != null &&
                (target == null || target == preview || states[target] != PageImageState.Loaded)
            ) {
                PageImage(preview, if (target == preview) attempt else 0)
            }
            if (target != null && target != preview) PageImage(target, attempt)
            if (index == currentPage && target != null && imageState == PageImageState.Failed && animation == null) {
                ViewerRetry(onRetry = {
                    states.remove(target)
                    attempt++
                }, overlayLabel = strings.loadRetry)
            }
            if (index == 0 && currentPage == 0 && animation != null) animation(pagerMaxWidth)
        }
    }
}
