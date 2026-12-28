package com.pixiv.reader.core.ui.component.image

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Size
import me.saket.telephoto.zoomable.rememberZoomableState
import me.saket.telephoto.zoomable.zoomable

/** 基于 telephoto 的可缩放图片；放大时通过 [onZoomChanged] 回调 true 供外层 Pager 禁用翻页，内置加载指示与失败就地重试。 */
@Composable
fun ZoomableImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    /** 原图加载期间原地垫底的已缓存预览图（避免切换原图时画面闪黑）。 */
    placeholderModel: Any? = null,
    onZoomChanged: ((Boolean) -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    onTapAt: ((Offset, IntSize) -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    stripRatio: Float? = null,
    pageNumber: Int? = null,
    onSizeResolved: ((Int, Int) -> Unit)? = null,
) {
    val zoomState = if (stripRatio == null) rememberZoomableState() else null
    var retryNonce by remember(model) { mutableIntStateOf(0) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val context = LocalContext.current
    val extremeStrip = stripRatio != null && stripRatio < .28f
    val request = remember(model, retryNonce, context, extremeStrip) {
        ImageRequest.Builder(context)
            .data(model)
            .setParameter("retry_nonce", retryNonce, memoryCacheKey = null)
            // 极长条漫限制解码高度，避免超出低端机 GPU 纹理上限。
            .apply { if (extremeStrip) size(Size(Dimension.Undefined, Dimension(4096))) }
            .build()
    }
    val hasPreviewFallback = placeholderModel != null && placeholderModel != model

    SubcomposeAsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier.clipToBounds(),
        onSuccess = { result ->
            val image = result.result.drawable
            onSizeResolved?.invoke(image.intrinsicWidth, image.intrinsicHeight)
        },
        loading = {
            ViewerLoading(
                pageNumber = pageNumber,
                modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
                preview = if (hasPreviewFallback) {
                    {
                        AsyncImage(
                            model = placeholderModel,
                            contentDescription = contentDescription,
                            contentScale = contentScale,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else null,
            )
        },
        error = { ImageFeedback(failed = true, showProgress = true, viewer = true, retry = { retryNonce++ }) },
        success = {
            if (zoomState == null) SubcomposeAsyncImageContent(modifier = Modifier.fillMaxSize())
            else SubcomposeAsyncImageContent(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (onTapAt != null) Modifier.onSizeChanged { containerSize = it } else Modifier)
                    .zoomable(
                        state = zoomState,
                        onClick = { offset ->
                            if (onTapAt != null) onTapAt(offset, containerSize) else onClick?.invoke()
                        },
                        onLongClick = onLongClick?.let { cb -> { _: Offset -> cb() } },
                    ),
            )
        },
    )

    if (zoomState == null) return
    val zoomed by remember(zoomState) { derivedStateOf { (zoomState.zoomFraction ?: 0f) > 0.01f } }
    val latestZoom = androidx.compose.runtime.rememberUpdatedState(onZoomChanged)
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { latestZoom.value?.invoke(false) }
    }
    SideEffect { onZoomChanged?.invoke(zoomed) }
}
