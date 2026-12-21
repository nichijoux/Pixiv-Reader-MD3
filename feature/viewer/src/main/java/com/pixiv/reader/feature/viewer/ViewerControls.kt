package com.pixiv.reader.feature.viewer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Wallpaper
import androidx.compose.material3.FilledIconToggleButton
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.HorizontalFloatingToolbar
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.model.IllustPageInfo
import com.pixiv.reader.core.ui.component.detail.rememberFavoriteBounceScale
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors

@Composable
internal fun ViewerPageScrubber(
    currentIndex: Int,
    pages: List<IllustPageInfo>,
    onJumpToPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val pageCount = pages.size
    val maxIndex = (pageCount - 1).coerceAtLeast(1)
    var draggingFraction by remember { mutableStateOf<Float?>(null) }
    val currentIdxState by rememberUpdatedState(currentIndex)
    val pageCountState by rememberUpdatedState(pageCount)
    val onJumpState by rememberUpdatedState(onJumpToPage)
    val shownFraction = (draggingFraction ?: (currentIndex.toFloat() / maxIndex)).coerceIn(0f, 1f)
    val shownIndex = scrubberPageIndex(shownFraction, pageCount)
    val labelStyle = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val previewWidth = 68.dp
            val previewHeight = 92.dp
            val maxOffset = (maxWidth - previewWidth).coerceAtLeast(0.dp)
            val offsetX = maxOffset * shownFraction
            androidx.compose.animation.AnimatedVisibility(
                visible = draggingFraction != null,
                enter = fadeIn() + scaleIn(initialScale = 0.88f),
                exit = fadeOut() + scaleOut(targetScale = 0.88f),
                modifier = Modifier
                    .padding(bottom = Spacing.sm)
                    .offset(x = offsetX),
            ) {
                val previewPage = pages.getOrNull(shownIndex)
                Box(
                    modifier = Modifier
                        .size(width = previewWidth, height = previewHeight)
                        .clip(AppShapes.card)
                        .background(Color.Black.copy(alpha = 0.82f))
                        .border(1.dp, Color.White.copy(alpha = 0.28f), AppShapes.card),
                ) {
                    PixivImage(
                        url = previewPage?.displayUrl ?: previewPage?.originalUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Text(
                        text = "${shownIndex + 1} / $pageCount",
                        style = labelStyle,
                        color = Color.White,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.62f))
                            .padding(vertical = 2.dp),
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(46.dp)
                .clip(AppShapes.pill)
                .background(ImageScrim)
                .border(0.5.dp, Color.White.copy(alpha = 0.16f), AppShapes.pill)
                .padding(horizontal = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            Text(
                text = "${shownIndex + 1}",
                style = labelStyle,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
            )
            val haptic = rememberHapticCue()
            val thumbRadiusDp by animateDpAsState(
                targetValue = if (draggingFraction != null) 7.dp else 5.dp,
                animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
                label = "viewerScrubberThumb",
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val paddingPx = 8.dp.toPx()
                            val usable = (size.width - paddingPx * 2f).coerceAtLeast(1f)
                            val fraction = ((offset.x - paddingPx) / usable).coerceIn(0f, 1f)
                            val target = scrubberPageIndex(fraction, pageCountState)
                            if (target != currentIdxState) haptic(PixivHaptics.HapticCue.SELECT)
                            onJumpState(target)
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                val paddingPx = 8.dp.toPx()
                                val usable = (size.width - paddingPx * 2f).coerceAtLeast(1f)
                                val fraction = ((offset.x - paddingPx) / usable).coerceIn(0f, 1f)
                                draggingFraction = fraction
                                val target = scrubberPageIndex(fraction, pageCountState)
                                if (target != currentIdxState) {
                                    haptic(PixivHaptics.HapticCue.SELECT)
                                    onJumpState(target)
                                }
                            },
                            onHorizontalDrag = { change, _ ->
                                change.consume()
                                val paddingPx = 8.dp.toPx()
                                val usable = (size.width - paddingPx * 2f).coerceAtLeast(1f)
                                val fraction = ((change.position.x - paddingPx) / usable).coerceIn(0f, 1f)
                                draggingFraction = fraction
                                val target = scrubberPageIndex(fraction, pageCountState)
                                if (target != currentIdxState) {
                                    haptic(PixivHaptics.HapticCue.SELECT)
                                    onJumpState(target)
                                }
                            },
                            onDragEnd = {
                                val target = draggingFraction?.let { scrubberPageIndex(it, pageCountState) }
                                draggingFraction = null
                                if (target != null) onJumpState(target)
                            },
                            onDragCancel = {
                                draggingFraction = null
                            },
                        )
                    },
                contentAlignment = Alignment.Center,
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val trackHeight = 3.5.dp.toPx()
                    val thumbRadius = thumbRadiusDp.toPx()
                    val horizontalPad = 8.dp.toPx()
                    val trackLeft = horizontalPad
                    val trackWidth = (size.width - horizontalPad * 2f).coerceAtLeast(1f)
                    val centerY = size.height / 2f
                    val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)

                    drawRoundRect(
                        color = Color.White.copy(alpha = 0.25f),
                        topLeft = Offset(trackLeft, centerY - trackHeight / 2f),
                        size = Size(trackWidth, trackHeight),
                        cornerRadius = corner,
                    )
                    val activeWidth = (trackWidth * shownFraction).coerceIn(0f, trackWidth)
                    if (activeWidth > 0f) {
                        drawRoundRect(
                            color = Color.White.copy(alpha = 0.92f),
                            topLeft = Offset(trackLeft, centerY - trackHeight / 2f),
                            size = Size(activeWidth, trackHeight),
                            cornerRadius = corner,
                        )
                    }
                    drawCircle(
                        color = Color.White,
                        radius = thumbRadius,
                        center = Offset(trackLeft + activeWidth, centerY),
                    )
                }
            }
            Text(
                text = "$pageCount",
                style = labelStyle,
                color = Color.White.copy(alpha = 0.72f),
            )
        }
    }
}

@Composable
internal fun ViewerActionBar(
    modifier: Modifier = Modifier,
    illustId: Long,
    isBookmarked: Boolean,
    isGif: Boolean,
    isOriginal: Boolean,
    onBookmark: () -> Unit,
    onDownload: () -> Unit,
    onWallpaper: () -> Unit,
    onOriginal: () -> Unit,
) {
    val favoriteScale = rememberFavoriteBounceScale(illustId, isBookmarked)
    val haptic = rememberHapticCue()
    HorizontalFloatingToolbar(
        expanded = true,
        // 纯黑背景图上给悬浮胶囊补极淡白描边，避免边界融进背景
        modifier = modifier.border(0.5.dp, Color.White.copy(alpha = 0.14f), AppShapes.pill),
        colors = FloatingToolbarDefaults.standardFloatingToolbarColors().copy(
            // 黑底浏览场景：统一 ImageScrim（70% 黑）+ 白色/遮罩红内容
            toolbarContainerColor = ImageScrim,
            toolbarContentColor = Color.White,
        ),
    ) {
        IconButton(onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            onBookmark()
        }) {
            Icon(
                imageVector = if (isBookmarked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = stringResource(if (isBookmarked) R.string.viewer_menu_unbookmark else R.string.viewer_menu_bookmark),
                tint = if (isBookmarked) MaterialTheme.extendedColors.favoriteOnScrim else Color.White,
                modifier = Modifier.graphicsLayer {
                    scaleX = favoriteScale
                    scaleY = favoriteScale
                },
            )
        }
        IconButton(onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            onDownload()
        }) {
            Icon(
                imageVector = Icons.Filled.Download,
                contentDescription = stringResource(R.string.viewer_menu_download_original),
            )
        }
        IconButton(onClick = {
            haptic(PixivHaptics.HapticCue.SELECT)
            onWallpaper()
        }, enabled = !isGif) {
            Icon(
                imageVector = Icons.Filled.Wallpaper,
                contentDescription = stringResource(R.string.viewer_cd_set_wallpaper),
            )
        }
        // 深底黑胶囊内显式配置配色，防止浅色系统下未选中态出现突兀浅灰块
        FilledIconToggleButton(
            checked = isOriginal,
            onCheckedChange = {
                haptic(PixivHaptics.HapticCue.TOGGLE)
                onOriginal()
            },
            enabled = !isGif,
            colors = IconButtonDefaults.filledIconToggleButtonColors(
                containerColor = Color.White.copy(alpha = 0.12f),
                contentColor = Color.White,
                checkedContainerColor = MaterialTheme.colorScheme.primary,
                checkedContentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = Color.White.copy(alpha = 0.35f),
            ),
        ) {
            Icon(
                imageVector = Icons.Filled.HighQuality,
                contentDescription = stringResource(R.string.viewer_cd_view_original),
            )
        }
    }
}
