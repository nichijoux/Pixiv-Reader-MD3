package com.pixiv.reader.feature.viewer

import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Size
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.ui.component.image.ViewerLoading
import com.pixiv.reader.core.ui.component.image.ViewerRetry
import com.pixiv.reader.core.ui.component.image.ZoomableVerticalCanvas
import com.pixiv.reader.core.ui.component.image.resolveFallbackAspectRatio
import com.pixiv.reader.core.ui.component.image.resolvePageAspectRatio

/** 多图按实际宽高比无缝铺满，切换原图时保留缓存的预览图。 */
@Composable
internal fun SeamlessWebtoonViewer(
    illustKey: Long,
    pages: List<IllustPageInfo>,
    isOriginal: Boolean,
    state: LazyListState,
    onPageSizeResolved: (index: Int, width: Int, height: Int) -> Unit,
    onToggleBars: () -> Unit,
    onZoomChanged: (Boolean) -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val fallbackRatio = remember(pages) {
        val first = pages.firstOrNull()
        resolveFallbackAspectRatio(first?.width ?: 0, first?.height ?: 0)
    }
    val latestOnSizeResolved by rememberUpdatedState(onPageSizeResolved)

    ZoomableVerticalCanvas(
        contentKey = illustKey,
        state = state,
        onToggleChrome = onToggleBars,
        onZoomChanged = onZoomChanged,
        onLongClick = onLongClick,
        modifier = modifier,
    ) {
        itemsIndexed(
            items = pages,
            key = { index, _ -> index },
        ) { index, page ->
            val ratio = resolvePageAspectRatio(page.width, page.height, fallbackRatio)
            val model = if (isOriginal) page.originalUrl ?: page.displayUrl else page.displayUrl
            SeamlessPageItem(
                index = index,
                model = model,
                placeholderModel = if (isOriginal) page.displayUrl else null,
                aspectRatio = ratio,
                onSizeResolved = { w, h -> latestOnSizeResolved(index, w, h) },
            )
        }
    }
}

private const val MAX_EXTREME_STRIP_DECODE_HEIGHT = 4096
private const val EXTREME_STRIP_RATIO_THRESHOLD = 0.28f

@Composable
private fun SeamlessPageItem(
    index: Int,
    model: String?,
    placeholderModel: String?,
    aspectRatio: Float,
    onSizeResolved: (width: Int, height: Int) -> Unit,
) {
    var retryNonce by remember(model) { mutableIntStateOf(0) }
    val context = LocalContext.current
    val isExtremeStrip = aspectRatio < EXTREME_STRIP_RATIO_THRESHOLD
    val hasPreviewFallback = placeholderModel != null && placeholderModel != model
    val request = remember(model, retryNonce, isExtremeStrip, context) {
        ImageRequest.Builder(context)
            .data(model)
            .setParameter("retry_nonce", retryNonce, memoryCacheKey = null)
            .apply {
                // 超长条漫（高宽比 > 3.5）限制解码高度防低端机 GPU 纹理上限崩溃
                if (isExtremeStrip) {
                    size(Size(Dimension.Undefined, Dimension(MAX_EXTREME_STRIP_DECODE_HEIGHT)))
                }
            }
            .build()
    }

    SubcomposeAsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.FillWidth,
        onSuccess = { result ->
            val drawable = result.result.drawable
            val w = drawable.intrinsicWidth
            val h = drawable.intrinsicHeight
            if (w > 0 && h > 0) {
                onSizeResolved(w, h)
            }
        },
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(aspectRatio),
        loading = {
            ViewerLoading(
                pageNumber = index + 1,
                preview = if (hasPreviewFallback) {
                    {
                        AsyncImage(
                            model = placeholderModel,
                            contentDescription = null,
                            contentScale = ContentScale.FillWidth,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                } else null,
            )
        },
        error = { ViewerRetry(onRetry = { retryNonce++ }) },
        success = {
            SubcomposeAsyncImageContent(
                modifier = Modifier.fillMaxSize(),
            )
        },
    )
}
