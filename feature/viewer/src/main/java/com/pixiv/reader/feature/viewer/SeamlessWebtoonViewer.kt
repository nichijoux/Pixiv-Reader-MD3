package com.pixiv.reader.feature.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import coil.size.Dimension
import coil.size.Size
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.ui.R as CoreUiR
import com.pixiv.reader.core.ui.component.image.ZoomableImage
import com.pixiv.reader.core.ui.component.image.ZoomableVerticalCanvas
import com.pixiv.reader.core.ui.component.image.resolveFallbackAspectRatio
import com.pixiv.reader.core.ui.component.image.resolvePageAspectRatio
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Spacing

/**
 * 作品无缝竖向查看器：
 * - 单图作品走居中 Fit 全屏 [ZoomableImage]；
 * - 多图作品复用 core:ui [ZoomableVerticalCanvas]，按每 P 真实宽高比 0 缝隙按宽铺满，
 *   并在切换原图时以已缓存预览图垫底，实现零黑屏原地变清晰。
 */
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
    if (pages.size == 1) {
        val page = pages.first()
        ZoomableImage(
            model = if (isOriginal) page.originalUrl ?: page.displayUrl else page.displayUrl,
            placeholderModel = if (isOriginal) page.displayUrl else null,
            contentDescription = null,
            modifier = modifier.fillMaxSize(),
            onClick = onToggleBars,
            onZoomChanged = onZoomChanged,
            onLongClick = onLongClick,
        )
        return
    }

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
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                if (hasPreviewFallback) {
                    AsyncImage(
                        model = placeholderModel,
                        contentDescription = null,
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(ImageScrim)
                            .padding(Spacing.sm),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            color = Color.White.copy(alpha = 0.9f),
                            strokeWidth = 2.dp,
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(28.dp),
                            color = Color.White.copy(alpha = 0.7f),
                            strokeWidth = 2.5.dp,
                        )
                        Text(
                            text = "${index + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.5f),
                        )
                    }
                }
            }
        },
        error = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { retryNonce++ },
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                    modifier = Modifier.padding(Spacing.lg),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = stringResource(CoreUiR.string.retry),
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = stringResource(CoreUiR.string.detail_load_retry),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        },
        success = {
            SubcomposeAsyncImageContent(
                modifier = Modifier.fillMaxSize(),
            )
        },
    )
}
