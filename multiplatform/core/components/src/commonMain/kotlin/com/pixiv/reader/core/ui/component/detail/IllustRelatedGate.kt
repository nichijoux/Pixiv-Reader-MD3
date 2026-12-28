package com.pixiv.reader.core.ui.component.detail

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/**
 * 详情页底部相关作品「二次上滑」门槛状态机：
 * 首次从顶部滑到底部时不蓄力（防正常阅读简介/标签时误入瀑布流），
 * 落底后再次向上拖拽或轻拂越过阈值后解锁展开。
 */
internal class RelatedPullUpGateState(
    val thresholdPx: Float,
    val maxPullPx: Float,
    val minDragForFlingPx: Float,
    val flingVelocityThresholdPx: Float,
) {
    var pullPx: Float = 0f
        private set

    var scrolledDuringCurrentDrag: Boolean = false
        private set

    val progress: Float
        get() = if (thresholdPx <= 0f) 0f else (pullPx / thresholdPx).coerceIn(0f, 1f)

    val isReady: Boolean
        get() = pullPx >= thresholdPx

    /** 本轮拖拽实际驱动了列表向下滚动：先落底止步，需松手后额外上滑一次再开始蓄力。 */
    fun onListScrolledForward() {
        scrolledDuringCurrentDrag = true
        pullPx = 0f
    }

    /** 蓄力期间向下回拉（availableY > 0）先抵消蓄力，返回消费掉的像素量。 */
    fun onPullBack(availableY: Float): Float {
        if (availableY <= 0f || pullPx <= 0f) return 0f
        val consumed = minOf(availableY, pullPx)
        pullPx = (pullPx - consumed).coerceAtLeast(0f)
        return consumed
    }

    /** 触底状态下继续上滑（availableY < 0）累积蓄力，返回消费掉的向上位移（负值）。 */
    fun onOverscrollUp(availableY: Float, atBottom: Boolean): Float {
        if (!atBottom || scrolledDuringCurrentDrag || availableY >= 0f) return 0f
        val next = (pullPx + (-availableY)).coerceAtMost(maxPullPx)
        val actuallyUsed = next - pullPx
        pullPx = next
        return if (actuallyUsed > 0f || pullPx > 0f) availableY else 0f
    }

    /** 松手结算：判定拉距达标或触底快拂解锁，并复位本轮拖拽标记。 */
    fun onRelease(flingVelocityY: Float): Boolean {
        val unlocked = !scrolledDuringCurrentDrag && (
            pullPx >= thresholdPx ||
                (pullPx >= minDragForFlingPx && flingVelocityY <= -flingVelocityThresholdPx)
            )
        scrolledDuringCurrentDrag = false
        if (unlocked) {
            pullPx = 0f
        }
        return unlocked
    }

    fun resetPull() {
        pullPx = 0f
        scrolledDuringCurrentDrag = false
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun RelatedPullUpCard(
    pullPx: () -> Float,
    thresholdPx: Float,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colorScheme = MaterialTheme.colorScheme
    val accent = resolveAccent(SettingAccentBlue)
    val dark = colorScheme.surface.luminance() < 0.5f
    val badgeAlpha = if (dark) 0.18f else 0.12f
    val motion = MaterialTheme.motionScheme
    val interaction = remember { MutableInteractionSource() }
    val clampedProgress by remember(pullPx, thresholdPx) {
        derivedStateOf { if (thresholdPx > 0f) (pullPx() / thresholdPx).coerceIn(0f, 1f) else 0f }
    }
    val ready = clampedProgress >= 1f
    val progressAlpha = (clampedProgress * 4f).coerceIn(0f, 1f)

    val readySurface = accent.copy(alpha = if (dark) 0.16f else 0.10f)
        .compositeOver(colorScheme.surfaceContainer)
    val activeIndicatorBg = accent.copy(alpha = badgeAlpha)
        .compositeOver(colorScheme.surfaceContainerHigh)
    val restBorder = colorScheme.outlineVariant.copy(alpha = 0.45f)
    val activeBorder = accent.copy(alpha = if (dark) 0.55f else 0.42f)

    val containerColor = if (ready) {
        readySurface
    } else {
        lerp(colorScheme.surfaceContainer, readySurface, clampedProgress * 0.6f)
    }
    val borderColor = if (ready) activeBorder else lerp(restBorder, activeBorder, clampedProgress)
    val titleColor by animateColorAsState(
        targetValue = if (ready) accent else colorScheme.onSurface,
        animationSpec = motion.fastEffectsSpec(),
        label = "relatedGateTitleColor",
    )
    // 随拉动进度连续插值，避免在 0f 阈值处二值跳变引起回弹闪烁
    val indicatorBgColor = lerp(
        colorScheme.surfaceContainerHigh,
        activeIndicatorBg,
        if (ready) 1f else clampedProgress,
    )
    val chevronTint = lerp(
        colorScheme.onSurfaceVariant,
        accent,
        if (ready) 1f else clampedProgress,
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (ready) 180f else 0f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "relatedGateChevron",
    )

    Surface(
        onClick = onExpand,
        interactionSource = interaction,
        shape = MaterialTheme.shapes.extraLarge,
        color = containerColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .padding(top = Spacing.sm, bottom = Spacing.smPlus)
            .graphicsLayer { translationY = -(pullPx() * 0.16f).coerceIn(0f, 14.dp.toPx()) }
            .pressScale(interaction),
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = Spacing.lg, vertical = Spacing.mdPlus),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                AccentIconBadge(
                    icon = Icons.Filled.AutoAwesome,
                    accent = SettingAccentBlue,
                    size = Sizes.s40,
                    cornerRadius = 12.dp,
                    iconSize = Sizes.s20,
                )
                Column(modifier = Modifier.weight(1f)) {
                    AnimatedContent(
                        targetState = ready,
                        transitionSpec = {
                            fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
                        },
                        label = "relatedGateHint",
                    ) { isReady ->
                        Text(
                            text = stringResource(
                                if (isReady) Res.string.detail_related_release_hint else Res.string.detail_related_pull_hint,
                            ),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = titleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = stringResource(Res.string.detail_related_pull_subhint),
                        style = MaterialTheme.typography.bodySmall,
                        color = colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = Spacing.xxs),
                    )
                }
                Box(
                    modifier = Modifier
                        .size(Sizes.s36)
                        .clip(AppShapes.circle)
                        .background(indicatorBgColor),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val sweep = 360f * clampedProgress
                        if (sweep > 1f) {
                            val strokePx = 2.dp.toPx()
                            val inset = strokePx / 2f
                            drawArc(
                                color = accent.copy(alpha = progressAlpha),
                                startAngle = -90f,
                                sweepAngle = sweep,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - strokePx, size.height - strokePx),
                                style = Stroke(width = strokePx, cap = StrokeCap.Round),
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = null,
                        tint = chevronTint,
                        modifier = Modifier
                            .size(Sizes.s20)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
            }
            if (clampedProgress > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth(clampedProgress)
                        .height(2.5.dp)
                        .background(accent.copy(alpha = 0.85f * progressAlpha)),
                )
            }
        }
    }
}

@Composable
internal fun RelatedSectionHeader(
    title: String,
    onCollapse: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val collapseInteraction = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = Spacing.smPlus, bottom = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        SectionTitle(
            text = title,
            icon = Icons.Filled.AutoAwesome,
            accent = SettingAccentBlue,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Surface(
            onClick = onCollapse,
            interactionSource = collapseInteraction,
            shape = AppShapes.pill,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
            modifier = Modifier.pressScale(collapseInteraction),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = Spacing.md, vertical = Spacing.xsPlus),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xxs),
            ) {
                Icon(
                    imageVector = Icons.Rounded.KeyboardArrowUp,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(Sizes.s16),
                )
                Text(
                    text = stringResource(Res.string.detail_related_collapse),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
internal fun RelatedWaterfallSkeleton(modifier: Modifier = Modifier) {
    val pulse = skeletonPulseColor(label = "relatedWaterfallSkeleton")
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SkeletonCardPlaceholder(aspectRatio = 0.78f, pulse = pulse)
            SkeletonCardPlaceholder(aspectRatio = 1.15f, pulse = pulse)
        }
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            SkeletonCardPlaceholder(aspectRatio = 1.05f, pulse = pulse)
            SkeletonCardPlaceholder(aspectRatio = 0.75f, pulse = pulse)
        }
    }
}

@Composable
private fun SkeletonCardPlaceholder(
    aspectRatio: Float,
    pulse: () -> androidx.compose.ui.graphics.Color,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(AppShapes.cardLarge)
            .background(MaterialTheme.colorScheme.surfaceContainer),
    ) {
        SkeletonBlock(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(AppShapes.cardLargeTop),
            color = pulse,
        )
        Column(
            modifier = Modifier.padding(Spacing.smPlus),
            verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
        ) {
            SkeletonBlock(
                modifier = Modifier
                    .fillMaxWidth(0.8f)
                    .height(14.dp)
                    .clip(AppShapes.tiny),
                color = pulse,
            )
            SkeletonBlock(
                modifier = Modifier
                    .fillMaxWidth(0.5f)
                    .height(12.dp)
                    .clip(AppShapes.tiny),
                color = pulse,
            )
        }
    }
}
