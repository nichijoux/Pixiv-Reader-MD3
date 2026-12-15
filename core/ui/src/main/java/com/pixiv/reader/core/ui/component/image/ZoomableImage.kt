package com.pixiv.reader.core.ui.component.image

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.compose.SubcomposeAsyncImageContent
import coil.request.ImageRequest
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Spacing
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
) {
    val zoomState = rememberZoomableState()
    var retryNonce by remember(model) { mutableIntStateOf(0) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val context = LocalContext.current
    val request = remember(model, retryNonce, context) {
        ImageRequest.Builder(context)
            .data(model)
            .setParameter("retry_nonce", retryNonce, memoryCacheKey = null)
            .build()
    }
    val hasPreviewFallback = placeholderModel != null && placeholderModel != model

    SubcomposeAsyncImage(
        model = request,
        contentDescription = contentDescription,
        contentScale = contentScale,
        modifier = modifier.clipToBounds(),
        loading = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
                contentAlignment = Alignment.Center,
            ) {
                if (hasPreviewFallback) {
                    AsyncImage(
                        model = placeholderModel,
                        contentDescription = contentDescription,
                        contentScale = contentScale,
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
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        color = Color.White.copy(alpha = 0.8f),
                        strokeWidth = 2.5.dp,
                    )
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
                        contentDescription = stringResource(R.string.retry),
                        tint = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = stringResource(R.string.detail_load_retry),
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White.copy(alpha = 0.85f),
                    )
                }
            }
        },
        success = {
            SubcomposeAsyncImageContent(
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

    val zoomed = (zoomState.zoomFraction ?: 0f) > 0.01f
    val latestZoom = androidx.compose.runtime.rememberUpdatedState(onZoomChanged)
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose { latestZoom.value?.invoke(false) }
    }
    SideEffect { onZoomChanged?.invoke(zoomed) }
}
