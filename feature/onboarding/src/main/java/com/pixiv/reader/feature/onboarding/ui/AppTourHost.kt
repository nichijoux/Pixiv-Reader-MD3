package com.pixiv.reader.feature.onboarding.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.ui.useRail
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.LocalAppTourRevealState
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.onboarding.R
import com.svenjacobs.reveal.Reveal
import com.svenjacobs.reveal.RevealOverlayArrangement
import com.svenjacobs.reveal.RevealOverlayScope
import com.svenjacobs.reveal.effect.dim.DimRevealOverlayEffect
import com.svenjacobs.reveal.rememberRevealState
import com.svenjacobs.reveal.shapes.balloon.Arrow
import com.svenjacobs.reveal.shapes.balloon.Balloon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private enum class TourAnchorZone { TOP_BAR, NAV_BAR }

private data class AppTourStep(
    val target: AppTourTarget,
    val zone: TourAnchorZone,
    @param:StringRes val titleRes: Int,
    @param:StringRes val descRes: Int,
)

private val APP_TOUR_STEPS = listOf(
    AppTourStep(
        target = AppTourTarget.HOME_SEARCH,
        zone = TourAnchorZone.TOP_BAR,
        titleRes = R.string.tour_search_title,
        descRes = R.string.tour_search_desc,
    ),
    AppTourStep(
        target = AppTourTarget.HOME_NOTIFICATIONS,
        zone = TourAnchorZone.TOP_BAR,
        titleRes = R.string.tour_notifications_title,
        descRes = R.string.tour_notifications_desc,
    ),
    AppTourStep(
        target = AppTourTarget.TAB_MANGA,
        zone = TourAnchorZone.NAV_BAR,
        titleRes = R.string.tour_manga_title,
        descRes = R.string.tour_manga_desc,
    ),
    AppTourStep(
        target = AppTourTarget.TAB_NOVEL,
        zone = TourAnchorZone.NAV_BAR,
        titleRes = R.string.tour_novel_title,
        descRes = R.string.tour_novel_desc,
    ),
    AppTourStep(
        target = AppTourTarget.TAB_FOLLOW,
        zone = TourAnchorZone.NAV_BAR,
        titleRes = R.string.tour_follow_title,
        descRes = R.string.tour_follow_desc,
    ),
    AppTourStep(
        target = AppTourTarget.TAB_ME,
        zone = TourAnchorZone.NAV_BAR,
        titleRes = R.string.tour_me_title,
        descRes = R.string.tour_me_desc,
    ),
)

/**
 * 登录后实景聚光灯引导宿主（基于 svenjacobs/reveal，driver.js 风格）：
 * 通过 [LocalAppTourRevealState] 跨模块收集主壳与首页真实控件坐标，支持圆角挖孔、指向气泡、步骤进退与跳过。
 */
@Composable
fun AppTourHost(
    active: Boolean,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val revealState = rememberRevealState()
    val scope = rememberCoroutineScope()
    val haptic = rememberHapticCue()
    val useRail = currentWindowSizeClass().useRail()
    var stepIndex by remember { mutableIntStateOf(0) }

    fun finishTour() {
        scope.launch {
            revealState.hide()
            onFinish()
        }
    }

    fun moveToStep(targetIndex: Int) {
        scope.launch {
            var idx = targetIndex
            while (idx in APP_TOUR_STEPS.indices) {
                val target = APP_TOUR_STEPS[idx].target
                if (revealState.containsRevealable(target) && revealState.tryReveal(target)) {
                    stepIndex = idx
                    return@launch
                }
                idx += if (targetIndex >= stepIndex) 1 else -1
            }
            revealState.hide()
            onFinish()
        }
    }

    fun goNext() {
        haptic(PixivHaptics.HapticCue.SELECT)
        if (stepIndex < APP_TOUR_STEPS.lastIndex) {
            moveToStep(stepIndex + 1)
        } else {
            finishTour()
        }
    }

    fun goPrevious() {
        if (stepIndex > 0) {
            haptic(PixivHaptics.HapticCue.SELECT)
            moveToStep(stepIndex - 1)
        }
    }

    // 首次进入主壳或重看引导时等待首步目标（首页搜索栏）完成布局测量后再点亮，超时才回退到首个可用目标
    LaunchedEffect(active) {
        if (!active) {
            revealState.hide()
            return@LaunchedEffect
        }
        stepIndex = 0
        delay(240)
        val primaryTarget = APP_TOUR_STEPS.first().target
        repeat(15) {
            if (revealState.containsRevealable(primaryTarget) && revealState.tryReveal(primaryTarget)) {
                stepIndex = 0
                return@LaunchedEffect
            }
            delay(60)
        }
        val fallbackIndex = APP_TOUR_STEPS.indexOfFirst { revealState.containsRevealable(it.target) }
        if (fallbackIndex >= 0 && revealState.tryReveal(APP_TOUR_STEPS[fallbackIndex].target)) {
            stepIndex = fallbackIndex
        } else {
            onFinish()
        }
    }

    BackHandler(enabled = active && revealState.isVisible) {
        if (stepIndex > 0) goPrevious() else finishTour()
    }

    CompositionLocalProvider(LocalAppTourRevealState provides revealState) {
        Reveal(
            modifier = modifier.fillMaxSize(),
            revealState = revealState,
            overlayEffect = DimRevealOverlayEffect(color = Color.Black.copy(alpha = 0.72f)),
            onRevealableClick = { goNext() },
            onOverlayClick = { goNext() },
            overlayContent = { key ->
                val target = key as? AppTourTarget ?: return@Reveal
                val index = APP_TOUR_STEPS.indexOfFirst { it.target == target }
                if (index < 0) return@Reveal
                val step = APP_TOUR_STEPS[index]
                TourPopoverBalloon(
                    step = step,
                    stepIndex = index,
                    totalSteps = APP_TOUR_STEPS.size,
                    useRail = useRail,
                    onPrevious = ::goPrevious,
                    onNext = ::goNext,
                    onSkip = ::finishTour,
                )
            },
        ) {
            content()
        }
    }
}

@Composable
private fun RevealOverlayScope.TourPopoverBalloon(
    step: AppTourStep,
    stepIndex: Int,
    totalSteps: Int,
    useRail: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onSkip: () -> Unit,
) {
    val (alignModifier, arrow) = when {
        step.zone == TourAnchorZone.TOP_BAR -> Pair(
            Modifier.align(RevealOverlayArrangement.Bottom),
            Arrow.top(),
        )
        useRail -> Pair(
            Modifier.align(RevealOverlayArrangement.End),
            Arrow.start(),
        )
        else -> Pair(
            Modifier.align(RevealOverlayArrangement.Top),
            Arrow.bottom(),
        )
    }

    Balloon(
        arrow = arrow,
        backgroundColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        cornerRadius = 16.dp,
        elevation = 8.dp,
        modifier = alignModifier
            .padding(horizontal = Spacing.md, vertical = Spacing.sm)
            .widthIn(max = 312.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Spacing.lg),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    shape = AppShapes.pill,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = stringResource(R.string.tour_step_counter, stepIndex + 1, totalSteps),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = Spacing.smPlus, vertical = Spacing.xxs),
                    )
                }
                Spacer(Modifier.weight(1f))
                TextButton(
                    onClick = onSkip,
                    contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 0.dp),
                ) {
                    Text(
                        text = stringResource(R.string.onboarding_skip),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(Spacing.xsPlus))

            Text(
                text = stringResource(step.titleRes),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )

            Spacer(Modifier.height(Spacing.xs))

            Text(
                text = stringResource(step.descRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Spacer(Modifier.height(Spacing.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    repeat(totalSteps) { dotIdx ->
                        val selected = dotIdx == stepIndex
                        val dotWidth by animateDpAsState(
                            targetValue = if (selected) 16.dp else 6.dp,
                            label = "tour_dot_$dotIdx",
                        )
                        Box(
                            modifier = Modifier
                                .height(6.dp)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(
                                    if (selected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                ),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (stepIndex > 0) {
                    TextButton(
                        onClick = onPrevious,
                        contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 0.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.tour_prev),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    Spacer(Modifier.width(Spacing.xs))
                }
                Button(
                    onClick = onNext,
                    shape = AppShapes.pill,
                    contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.xs),
                ) {
                    Text(
                        text = stringResource(
                            if (stepIndex == totalSteps - 1) R.string.tour_done else R.string.onboarding_next,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
