package com.pixiv.reader.core.ui.component.detail

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors
import kotlinx.coroutines.delay

/** Android 和桌面共享翻页高度、双击反馈、页码与全屏入口。 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun IllustPagerFrame(
    illustId: Long?,
    currentPage: Int,
    pageCount: Int,
    effectiveRatio: Float,
    containerColor: Color,
    placeholderOnly: Boolean,
    showLoading: Boolean,
    strings: IllustDetailStrings,
    onOpenViewer: (Int) -> Unit,
    onDoubleTapFavorite: (() -> Unit)?,
    heroModifier: Modifier = Modifier,
    content: @Composable BoxScope.(Dp) -> Unit,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .background(containerColor),
    ) {
        val targetHeight = if (effectiveRatio > 0f) maxWidth / effectiveRatio else 400.dp
        // LaunchedEffect 非组合上下文，须在组合期提前捕获 motionScheme
        val heightSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Dp>()
        val heightAnim = remember { Animatable(targetHeight, Dp.VectorConverter) }
        var heightSettled by remember { mutableStateOf(false) }
        var lastPageForHeight by remember { mutableIntStateOf(currentPage) }
        LaunchedEffect(currentPage, targetHeight) {
            val firstComposition = !heightSettled
            val pageChanged = !firstComposition && lastPageForHeight != currentPage
            // 先落标记再启动动画，防止动画被打断重入时重复判定为换页
            heightSettled = true
            lastPageForHeight = currentPage
            when {
                firstComposition -> heightAnim.snapTo(targetHeight)
                pageChanged -> heightAnim.animateTo(targetHeight, heightSpec)
                else -> heightAnim.snapTo(targetHeight)
            }
        }
        val pagerMaxWidth = maxWidth
        var heartBurstNonce by remember { mutableIntStateOf(0) }
        val heartScale = remember { Animatable(0f) }
        val heartAlpha = remember { Animatable(0f) }
        val haptic = rememberHapticCue()
        val latestDoubleTap by rememberUpdatedState(onDoubleTapFavorite)
        LaunchedEffect(heartBurstNonce) {
            if (heartBurstNonce == 0) return@LaunchedEffect
            heartAlpha.snapTo(1f)
            heartScale.snapTo(0.4f)
            heartScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
            )
            delay(220)
            heartAlpha.animateTo(0f, tween(220))
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(heightAnim.value)
                .then(heroModifier)
                .then(
                    if (onDoubleTapFavorite != null && !placeholderOnly) {
                        Modifier.pointerInput(illustId) {
                            detectTapGestures(
                                onDoubleTap = {
                                    haptic(PixivHaptics.HapticCue.SUCCESS)
                                    heartBurstNonce++
                                    latestDoubleTap?.invoke()
                                },
                            )
                        }
                    } else {
                        Modifier
                    },
                ),
        ) {
            content(pagerMaxWidth)
            if (!placeholderOnly) {
                if (showLoading) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        LoadingIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                }
                // 外层 48dp 隐形热区满足 M3 最小触控目标，内层保持 32dp 视觉按钮
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(start = Spacing.sm, end = 0.dp, bottom = 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .height(Sizes.s32)
                            .clip(AppShapes.card)
                            .background(ImageScrim)
                            .padding(horizontal = Spacing.md),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "${currentPage + 1} / ${pageCount}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                    }
                    val fullscreenInteraction = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(Sizes.s48)
                            .clickable(
                                role = Role.Button,
                                interactionSource = fullscreenInteraction,
                                indication = null,
                            ) { onOpenViewer(currentPage) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(Sizes.s32)
                                .clip(AppShapes.card)
                                .background(ImageScrim)
                                .indication(fullscreenInteraction, ripple(bounded = true, color = Color.White)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Fullscreen,
                                contentDescription = strings.fullscreen,
                                tint = Color.White,
                                modifier = Modifier.size(Sizes.s18),
                            )
                        }
                    }
                }
            }
            if (heartAlpha.value > 0.01f) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = null,
                    tint = MaterialTheme.extendedColors.favoriteOnScrim,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(72.dp)
                        .graphicsLayer {
                            scaleX = heartScale.value
                            scaleY = heartScale.value
                            alpha = heartAlpha.value
                        },
                )
            }
        }
    }
}
