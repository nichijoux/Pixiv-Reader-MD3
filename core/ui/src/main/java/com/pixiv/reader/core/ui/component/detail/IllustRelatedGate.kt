package com.pixiv.reader.core.ui.component.detail

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent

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
    pullProgress: Float,
    ready: Boolean,
    dampedLiftDp: Dp,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = resolveAccent(SettingAccentBlue)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val badgeAlpha = if (dark) 0.18f else 0.12f
    val motion = MaterialTheme.motionScheme
    val interaction = remember { MutableInteractionSource() }
    val clampedProgress = pullProgress.coerceIn(0f, 1f)

    val containerColor by animateColorAsState(
        targetValue = if (ready) {
            accent.copy(alpha = if (dark) 0.22f else 0.14f)
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        animationSpec = motion.fastEffectsSpec(),
        label = "relatedGateColor",
    )
    val titleColor by animateColorAsState(
        targetValue = if (ready) accent else MaterialTheme.colorScheme.onSurface,
        animationSpec = motion.fastEffectsSpec(),
        label = "relatedGateTitleColor",
    )
    val chevronRotation by animateFloatAsState(
        targetValue = if (ready) 180f else 0f,
        animationSpec = motion.defaultSpatialSpec(),
        label = "relatedGateChevron",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = Spacing.smPlus)
            .graphicsLayer { translationY = -dampedLiftDp.toPx() }
            .pressScale(interaction)
            .clip(AppShapes.large)
            .background(containerColor)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
                onClick = onExpand,
            )
            .padding(horizontal = Spacing.lg, vertical = Spacing.mdPlus),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Box(
                    modifier = Modifier
                        .size(Sizes.s32)
                        .clip(AppShapes.circle)
                        .background(accent.copy(alpha = badgeAlpha)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.KeyboardArrowUp,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier
                            .size(Sizes.s20)
                            .graphicsLayer { rotationZ = chevronRotation },
                    )
                }
                AnimatedContent(
                    targetState = ready,
                    transitionSpec = {
                        fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
                    },
                    label = "relatedGateHint",
                ) { isReady ->
                    Text(
                        text = stringResource(
                            if (isReady) R.string.detail_related_release_hint else R.string.detail_related_pull_hint,
                        ),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = titleColor,
                    )
                }
            }
            Text(
                text = stringResource(R.string.detail_related_pull_subhint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(
                modifier = Modifier
                    .padding(top = Spacing.xxs)
                    .width(64.dp)
                    .height(3.dp)
                    .clip(AppShapes.pill)
                    .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            ) {
                if (clampedProgress > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(clampedProgress)
                            .fillMaxHeight()
                            .clip(AppShapes.pill)
                            .background(accent),
                    )
                }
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
        Text(
            text = stringResource(R.string.detail_related_collapse),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clip(AppShapes.pill)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .clickable(onClick = onCollapse)
                .padding(horizontal = Spacing.md, vertical = Spacing.xs),
        )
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
    pulse: androidx.compose.ui.graphics.Color,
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
