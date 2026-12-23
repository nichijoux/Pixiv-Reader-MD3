package com.pixiv.reader.core.ui.component.layout

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue

/** 可展开底栏面板的逐帧几何变换参数（由空间弹簧与透明通道解耦计算）。 */
internal data class ExpandablePanelTransform(
    val scaleX: Float,
    val scaleY: Float,
    val translationY: Float,
    val alpha: Float,
)

private const val PANEL_MIN_SCALE_X = 0.26f
private const val PANEL_MIN_SCALE_Y = 0.34f
private const val PANEL_UNMOUNT_EPSILON = 0.005f

internal fun computeExpandablePanelTransform(
    spatialProgress: Float,
    effectsProgress: Float,
    dropOffsetPx: Float,
): ExpandablePanelTransform {
    val scaleX = (PANEL_MIN_SCALE_X + (1f - PANEL_MIN_SCALE_X) * spatialProgress).coerceAtLeast(0.01f)
    val scaleY = (PANEL_MIN_SCALE_Y + (1f - PANEL_MIN_SCALE_Y) * spatialProgress).coerceAtLeast(0.01f)
    val translationY = (1f - spatialProgress) * dropOffsetPx
    return ExpandablePanelTransform(
        scaleX = scaleX,
        scaleY = scaleY,
        translationY = translationY,
        alpha = effectsProgress.coerceIn(0f, 1f),
    )
}

internal fun shouldKeepExpandablePanelComposed(
    expanded: Boolean,
    spatialProgress: Float,
    effectsProgress: Float,
): Boolean = expanded ||
    spatialProgress > PANEL_UNMOUNT_EPSILON ||
    effectsProgress > PANEL_UNMOUNT_EPSILON

/**
 * 锚定底栏触发按钮的丝滑展开面板容器：
 * - 展开时从右下角触发钮方向经欠阻尼空间弹簧平滑放大浮起，透明度先到位避免半透明拖影；
 * - 收起时沿原轨迹无回弹缩回触发钮，并在完全不可见后自动卸载组合以零触控残留；
 * - 外层 graphicsLayer 禁用裁剪，避免投影或上方缩略图浮层被裁切。
 */
@Composable
fun ExpandableBottomPanel(
    expanded: Boolean,
    modifier: Modifier = Modifier,
    anchorPivotX: Float = 0.90f,
    dropOffset: Dp = 28.dp,
    content: @Composable () -> Unit,
) {
    val transition = updateTransition(targetState = expanded, label = "expandableBottomPanel")
    val spatialProgress by transition.animateFloat(
        transitionSpec = {
            if (targetState) {
                spring(dampingRatio = 0.78f, stiffness = 420f)
            } else {
                spring(dampingRatio = 0.94f, stiffness = 540f)
            }
        },
        label = "expandableBottomPanelSpatial",
    ) { isExpanded -> if (isExpanded) 1f else 0f }

    val effectsProgress by transition.animateFloat(
        transitionSpec = {
            if (targetState) {
                tween(durationMillis = 150, easing = FastOutSlowInEasing)
            } else {
                tween(durationMillis = 130, easing = FastOutSlowInEasing)
            }
        },
        label = "expandableBottomPanelEffects",
    ) { isExpanded -> if (isExpanded) 1f else 0f }

    if (!shouldKeepExpandablePanelComposed(expanded, spatialProgress, effectsProgress)) return

    val dropOffsetPx = with(LocalDensity.current) { dropOffset.toPx() }
    val clampedPivotX = anchorPivotX.coerceIn(0f, 1f)

    Box(
        modifier = modifier.graphicsLayer {
            val transform = computeExpandablePanelTransform(
                spatialProgress = spatialProgress,
                effectsProgress = effectsProgress,
                dropOffsetPx = dropOffsetPx,
            )
            transformOrigin = TransformOrigin(clampedPivotX, 1f)
            scaleX = transform.scaleX
            scaleY = transform.scaleY
            translationY = transform.translationY
            alpha = transform.alpha
            clip = false
        },
    ) {
        content()
    }
}

/**
 * 与悬浮底栏同高并排的圆形触发组件（作品查看器 / 阅读器共用）：
 * 展开/收起时伴随按压缩放、承接回弹脉冲、底色过渡与图标变形，并触发触觉反馈。
 */
@Composable
fun ExpandablePanelTriggerButton(
    expanded: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    containerColor: Color,
    expandedContainerColor: Color,
    contentColor: Color,
    borderColor: Color,
    expandedBorderColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 60.dp,
    shadowElevation: Dp = 6.dp,
    enabled: Boolean = true,
    collapsedContent: @Composable () -> Unit,
    expandedContent: @Composable () -> Unit = {
        Icon(
            imageVector = Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(24.dp),
        )
    },
) {
    val haptic = rememberHapticCue()
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed) 0.90f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "expandableTriggerPressScale",
    )
    // 切换状态时轻弹一次，模拟面板从按钮浮出或回落入按钮的承接手感
    val togglePulse = remember { Animatable(1f) }
    var initialized by remember { mutableStateOf(false) }
    LaunchedEffect(expanded) {
        if (!initialized) {
            initialized = true
            return@LaunchedEffect
        }
        togglePulse.snapTo(if (expanded) 0.94f else 1.07f)
        togglePulse.animateTo(
            targetValue = 1f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
        )
    }
    val bgColor by animateColorAsState(
        targetValue = if (expanded) expandedContainerColor else containerColor,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "expandableTriggerBg",
    )
    val strokeColor by animateColorAsState(
        targetValue = if (expanded) expandedBorderColor else borderColor,
        animationSpec = MaterialTheme.motionScheme.fastEffectsSpec(),
        label = "expandableTriggerBorder",
    )
    val fadeSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val scaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()

    Surface(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                val combined = pressScale * togglePulse.value
                scaleX = combined
                scaleY = combined
            },
        shape = CircleShape,
        color = bgColor,
        shadowElevation = shadowElevation,
        border = BorderStroke(0.5.dp, strokeColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .semantics { this.contentDescription = contentDescription }
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    enabled = enabled,
                    role = Role.Button,
                    onClick = {
                        haptic(PixivHaptics.HapticCue.TOGGLE)
                        onClick()
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = expanded,
                transitionSpec = {
                    (fadeIn(animationSpec = fadeSpec) +
                        scaleIn(initialScale = 0.72f, animationSpec = scaleSpec)) togetherWith
                        (fadeOut(animationSpec = fadeSpec) +
                            scaleOut(targetScale = 0.72f, animationSpec = scaleSpec))
                },
                label = "expandableTriggerIconMorph",
            ) { isExpanded ->
                if (isExpanded) {
                    expandedContent()
                } else {
                    collapsedContent()
                }
            }
        }
    }
}
