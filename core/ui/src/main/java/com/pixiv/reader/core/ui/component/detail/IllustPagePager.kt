package com.pixiv.reader.core.ui.component.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.network.ugoira.UgoiraState
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.image.UgoiraPlayer
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

private sealed interface PageImageState {
    data object Loading : PageImageState

    data class Loaded(val ratio: Float?) : PageImageState

    data object Failed : PageImageState
}

/** 已有可见预览图（Hero 种子或首页 medium 垫底图已就绪）时静默升级大图，不再叠加居中加载符打断画面。 */
internal fun shouldShowPageLoadingIndicator(
    placeholderOnly: Boolean,
    isPageImageLoading: Boolean,
    hasVisiblePreview: Boolean,
    isUgoiraLoading: Boolean,
): Boolean = !placeholderOnly && isPageImageLoading && !hasVisiblePreview && !isUgoiraLoading

// 种子与真图复用同一 Hero 容器，避免加载完成后重复播放转场。
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IllustPagePager(
    pages: List<IllustPageInfo>,
    onPageChange: (Int) -> Unit,
    onOpenViewer: (Int) -> Unit,
    ugoiraState: UgoiraState = UgoiraState.Idle,
    strings: IllustDetailStrings,
    illustId: Long? = null,
    placeholderUrl: String? = null,
    fallbackRatio: Float? = null,
    seed: HeroSeed? = null,
    state: PagerState? = null,
    onDoubleTapFavorite: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val useOriginalDetail = LocalIllustDisplayConfig.current.shouldUseOriginalDetail()
    fun pageImageUrl(page: IllustPageInfo?): String? = if (useOriginalDetail) {
        page?.originalUrl ?: page?.displayUrl
    } else {
        page?.displayUrl
    }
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
    val currentImageUrl = pageImageUrl(current)
    // 必须以 URL 为 key 同步重置状态，不可用 LaunchedEffect：Coil 内存命中走 Main.immediate 同步触发
    // onSuccess，若后续被 LaunchedEffect 覆盖回 Loading 会导致预加载页转圈永挂
    var imageState by remember(currentImageUrl) { mutableStateOf<PageImageState>(PageImageState.Loading) }
    var retryKey by remember(currentImageUrl) { mutableIntStateOf(0) }
    fun retry() {
        imageState = PageImageState.Loading
        retryKey++
    }

    val imageRatio = (imageState as? PageImageState.Loaded)?.ratio
    val webRatio = current
        ?.takeIf { it.width > 0 && it.height > 0 }
        ?.let { it.width.toFloat() / it.height.toFloat() }
    val effectiveRatio = if (placeholderOnly) {
        placeholderRatio
    } else {
        imageRatio ?: webRatio ?: fallbackRatio ?: 1.5f
    }
    // 整页大图未就绪前维持 surface 底色避免 Hero 接棒与加载期闪黑边，就绪后切黑底压 letterbox
    val containerColor = if (placeholderOnly || imageState is PageImageState.Loading) {
        MaterialTheme.colorScheme.surface
    } else {
        Color.Black
    }

    IllustPagerFrame(
        illustId = illustId,
        currentPage = currentPage,
        pageCount = pages.size,
        effectiveRatio = effectiveRatio,
        containerColor = containerColor,
        placeholderOnly = placeholderOnly,
        showLoading = shouldShowPageLoadingIndicator(
            placeholderOnly = placeholderOnly,
            isPageImageLoading = imageState is PageImageState.Loading,
            hasVisiblePreview = hasVisiblePreview,
            isUgoiraLoading = currentPage == 0 && ugoiraState is UgoiraState.Loading,
        ),
        strings = strings,
        onOpenViewer = onOpenViewer,
        onDoubleTapFavorite = onDoubleTapFavorite,
        heroModifier = if (illustId != null) Modifier.heroBoundsModifier(illustCoverKey(illustId)) else Modifier,
    ) { pagerMaxWidth ->
        val previewRequest = remember(context, page0PreviewUrl) {
            page0PreviewUrl?.let {
                ImageRequest.Builder(context)
                    .data(it)
                    .precision(Precision.INEXACT)
                    .build()
            }
        }
        @Composable
        fun PreviewUnderlay() {
            if (previewRequest != null) {
                AsyncImage(
                    model = previewRequest,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    onSuccess = { page0PreviewLoaded = true },
                )
            }
        }
        // 占位态 pages 为空，跳过 HorizontalPager 防索引越界，在同一 hero 容器内直接展示种子
        if (placeholderOnly) {
            PreviewUnderlay()
        } else {
            HorizontalPager(
                state = pagerState,
                beyondViewportPageCount = 1,
                modifier = Modifier.fillMaxSize(),
            ) { index ->
                val p = pages[index]
                val targetUrl = pageImageUrl(p)
                if (index == currentPage) {
                    Box {
                        // 仅第 1 页用已缓存的 medium 封面垫底，大图就绪前无空窗且避免多 P 后续页闪出封面图
                        if (index == 0) PreviewUnderlay()
                        val displayRequest = remember(context, targetUrl) {
                            ImageRequest.Builder(context)
                                .data(targetUrl)
                                .precision(Precision.INEXACT)
                                .build()
                        }
                        // 自增 retryKey 强制重建 AsyncImage 重新发起请求
                        key(retryKey) {
                            AsyncImage(
                                model = displayRequest,
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                                onSuccess = { res ->
                                    val d = res.result.drawable
                                    val ratio = if (d.intrinsicWidth > 0 && d.intrinsicHeight > 0) {
                                        d.intrinsicWidth.toFloat() / d.intrinsicHeight.toFloat()
                                    } else {
                                        null
                                    }
                                    imageState = PageImageState.Loaded(ratio)
                                },
                                onError = {
                                    imageState = PageImageState.Failed
                                },
                            )
                        }
                        // 动图封面失败不拦截播放，帧就绪后照常覆盖显示
                        if (imageState is PageImageState.Failed && ugoiraState !is UgoiraState.Ready) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(ImageScrim)
                                    .clickable { retry() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Icon(
                                        imageVector = Icons.Filled.Refresh,
                                        contentDescription = strings.loadRetry,
                                        tint = Color.White,
                                        modifier = Modifier.size(Sizes.s28),
                                    )
                                    Text(
                                        text = strings.loadRetry,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White,
                                        modifier = Modifier.padding(top = Spacing.xsPlus),
                                    )
                                }
                            }
                        }
                        if (index == 0) {
                            when (ugoiraState) {
                                is UgoiraState.Ready -> {
                                    val maxDecodeSize =
                                        with(LocalDensity.current) { pagerMaxWidth.roundToPx() }
                                    UgoiraPlayer(
                                        frames = ugoiraState.frames,
                                        modifier = Modifier.fillMaxSize(),
                                        maxDecodeSize = maxDecodeSize,
                                        contentScale = ContentScale.Fit,
                                    )
                                }

                                is UgoiraState.Loading -> {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(ImageScrim),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Column(
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                                        ) {
                                            LoadingIndicator(color = Color.White)
                                            Text(
                                                text = "${(ugoiraState.progress * 100).toInt()}%",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White,
                                            )
                                        }
                                    }
                                }

                                UgoiraState.Idle, UgoiraState.Failed -> Unit
                            }
                        }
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
    }
}
