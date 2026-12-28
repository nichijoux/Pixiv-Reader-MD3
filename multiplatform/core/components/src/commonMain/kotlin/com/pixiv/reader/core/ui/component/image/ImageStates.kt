package com.pixiv.reader.core.ui.component.image

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BrokenImage
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun ViewerLoading(
    modifier: Modifier = Modifier,
    pageNumber: Int? = null,
    preview: (@Composable () -> Unit)? = null,
) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        when {
            preview != null -> {
                preview()
                Box(
                    Modifier.clip(CircleShape).background(ImageScrim).padding(Spacing.sm),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(Modifier.size(20.dp), Color.White.copy(alpha = 0.9f), strokeWidth = 2.dp)
                }
            }
            pageNumber != null -> Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                CircularProgressIndicator(Modifier.size(28.dp), Color.White.copy(alpha = 0.7f), strokeWidth = 2.5.dp)
                Text(pageNumber.toString(), style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.5f))
            }
            else -> CircularProgressIndicator(Modifier.size(32.dp), Color.White.copy(alpha = 0.8f), strokeWidth = 2.5.dp)
        }
    }
}

@Composable
fun ViewerRetry(onRetry: () -> Unit, overlayLabel: String? = null) {
    val overlay = overlayLabel != null
    val color = if (overlay) Color.White else Color.White.copy(alpha = 0.85f)
    Box(
        modifier = Modifier.fillMaxSize()
            .then(if (overlay) Modifier.background(ImageScrim) else Modifier)
            .clickable(onClick = onRetry),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (overlay) Spacing.xsPlus else Spacing.sm),
            modifier = if (overlay) Modifier else Modifier.padding(Spacing.lg),
        ) {
            Icon(
                imageVector = Icons.Filled.Refresh,
                contentDescription = overlayLabel ?: stringResource(Res.string.retry),
                tint = color,
                modifier = Modifier.size(if (overlay) Sizes.s28 else 32.dp),
            )
            Text(
                text = overlayLabel ?: stringResource(Res.string.detail_load_retry),
                style = if (overlay) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge,
                color = color,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UgoiraProgress(progress: Float, modifier: Modifier = Modifier, compact: Boolean = false) {
    Box(modifier.background(ImageScrim), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (compact) Spacing.xsPlus else Spacing.sm),
        ) {
            LoadingIndicator(color = Color.White)
            Text(
                text = "${(progress * 100).toInt()}%",
                style = if (compact) MaterialTheme.typography.labelSmall else MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun UgoiraLoading() {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        LoadingIndicator(color = Color.White.copy(alpha = 0.85f))
        Text(
            text = stringResource(Res.string.viewer_ugoira_loading),
            style = MaterialTheme.typography.bodySmall,
            color = Color.White.copy(alpha = 0.8f),
        )
    }
}

@Composable
fun UgoiraFrameContent(
    frame: State<ImageBitmap?>,
    modifier: Modifier,
    contentScale: ContentScale,
    contentDescription: String? = stringResource(Res.string.ugoira_cd),
    loadingContent: (@Composable () -> Unit)? = null,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val dimensions by remember(frame) {
            derivedStateOf { frame.value?.let { Size(it.width.toFloat(), it.height.toFloat()) } }
        }
        val sourceSize = dimensions
        if (sourceSize != null) {
            val painter = remember(frame, sourceSize) {
                object : Painter() {
                    override val intrinsicSize: Size = sourceSize

                    override fun DrawScope.onDraw() {
                        val bitmap = frame.value ?: return
                        drawImage(bitmap, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                    }
                }
            }
            Image(painter, contentDescription, Modifier.fillMaxSize(), contentScale = contentScale)
        } else {
            loadingContent?.invoke()
        }
    }
}

@Composable
fun ImageFeedback(
    failed: Boolean,
    showProgress: Boolean,
    placeholder: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    viewer: Boolean = false,
    offline: Boolean = false,
    pageNumber: Int? = null,
    retry: (() -> Unit)? = null,
) {
    when {
        failed && retry == null -> PixivImageErrorContent(placeholder)
        failed && viewer -> ViewerRetry(
            onRetry = requireNotNull(retry),
            overlayLabel = if (offline) stringResource(Res.string.offline_image_missing) else null,
        )
        failed -> IconButton(onClick = requireNotNull(retry)) {
            Icon(Icons.Filled.Refresh, stringResource(Res.string.retry), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        showProgress && viewer -> ViewerLoading(pageNumber = pageNumber)
        showProgress -> PixivImageLoadingContent(placeholder)
    }
}

@Composable
fun PixivImageErrorContent(
    placeholder: Color,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(placeholder),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Filled.BrokenImage,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
            modifier = Modifier.size(Sizes.s28),
        )
    }
}

@Composable
fun PixivImageLoadingContent(
    placeholder: Color,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(placeholder),
    ) {
        LinearWavyProgressIndicator(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f),
        )
    }
}
