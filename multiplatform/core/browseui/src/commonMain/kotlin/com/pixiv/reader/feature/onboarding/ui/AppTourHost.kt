package com.pixiv.reader.feature.onboarding.ui

import com.pixiv.reader.shared.design.LocalReaderTours
import com.pixiv.reader.core.common.config.Tour
import com.pixiv.reader.shared.design.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.ui.useRail
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.LocalAppTourRevealState
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.component.layout.LocalBottomNavBarStyle
import com.pixiv.reader.core.ui.component.layout.currentWindowSizeClass
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.svenjacobs.reveal.Reveal
import com.svenjacobs.reveal.RevealOverlayArrangement
import com.svenjacobs.reveal.RevealOverlayScope
import com.svenjacobs.reveal.effect.dim.DimRevealOverlayEffect
import com.svenjacobs.reveal.rememberRevealState
import com.svenjacobs.reveal.shapes.balloon.Arrow
import com.svenjacobs.reveal.shapes.balloon.Balloon
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

enum class TourAnchorZone { TOP_BAR, NAV_BAR, BOTTOM_BAR }

internal const val TOUR_TAB_HOME = "home_tab"
const val TOUR_TAB_MANGA = "manga_tab"
const val TOUR_TAB_NOVEL = "novel_tab"

data class AppTourStep(
    val target: AppTourTarget,
    val zone: TourAnchorZone,
    val icon: ImageVector,
    val accent: Color,
    val titleRes: UiStringId,
    val descRes: UiStringId,
    val highlightRes: List<UiStringId> = emptyList(),
    val requiredTab: String? = null,
)

private val PHONE_NAV_HOME_STEP = AppTourStep(
    target = AppTourTarget.TAB_HOME,
    zone = TourAnchorZone.NAV_BAR,
    icon = Icons.Filled.Home,
    accent = SettingAccentBlue,
    titleRes = Res.string.tour_home_nav_title,
    descRes = Res.string.tour_home_nav_desc,
    highlightRes = listOf(
        Res.string.tour_home_nav_tag_top,
        Res.string.tour_home_nav_tag_scrub,
    ),
    requiredTab = TOUR_TAB_HOME,
)

private val RAIL_TOGGLE_STEP = AppTourStep(
    target = AppTourTarget.NAV_RAIL_TOGGLE,
    zone = TourAnchorZone.NAV_BAR,
    icon = Icons.Filled.Menu,
    accent = SettingAccentBlue,
    titleRes = Res.string.tour_rail_toggle_title,
    descRes = Res.string.tour_rail_toggle_desc,
    highlightRes = listOf(
        Res.string.tour_rail_tag_toggle,
        Res.string.tour_rail_tag_dual,
        Res.string.tour_rail_tag_comment,
    ),
    requiredTab = TOUR_TAB_HOME,
)

private val FLOATING_RAIL_STEP = RAIL_TOGGLE_STEP.copy(
    target = AppTourTarget.TAB_HOME,
    icon = Icons.Filled.Home,
    descRes = Res.string.appearance_setup_rail_floating_desc,
    highlightRes = listOf(
        Res.string.tour_home_nav_tag_top,
        Res.string.tour_rail_tag_dual,
        Res.string.tour_rail_tag_comment,
    ),
)

private val BASE_TOP_STEPS = listOf(
    AppTourStep(
        target = AppTourTarget.HOME_SEARCH,
        zone = TourAnchorZone.TOP_BAR,
        icon = Icons.Filled.Search,
        accent = SettingAccentBlue,
        titleRes = Res.string.tour_search_title,
        descRes = Res.string.tour_search_desc,
        highlightRes = listOf(
            Res.string.tour_search_tag_reverse,
            Res.string.tour_search_tag_filter,
            Res.string.tour_search_tag_batch,
        ),
        requiredTab = TOUR_TAB_HOME,
    ),
    AppTourStep(
        target = AppTourTarget.HOME_FEED_CHIPS,
        zone = TourAnchorZone.TOP_BAR,
        icon = Icons.Filled.AutoAwesome,
        accent = SettingAccentViolet,
        titleRes = Res.string.tour_feed_title,
        descRes = Res.string.tour_feed_desc,
        highlightRes = listOf(
            Res.string.tour_feed_tag_pinch,
            Res.string.tour_feed_tag_compact,
            Res.string.tour_feed_tag_full,
        ),
        requiredTab = TOUR_TAB_HOME,
    ),
)

private val BASE_NAV_STEPS = listOf(
    AppTourStep(
        target = AppTourTarget.TAB_MANGA,
        zone = TourAnchorZone.NAV_BAR,
        icon = Icons.Filled.Collections,
        accent = SettingAccentViolet,
        titleRes = Res.string.tour_manga_title,
        descRes = Res.string.tour_manga_desc,
        highlightRes = listOf(
            Res.string.tour_manga_tag_quick_menu,
            Res.string.tour_manga_tag_mute,
            Res.string.tour_tag_private_bookmark,
        ),
        requiredTab = TOUR_TAB_MANGA,
    ),
    AppTourStep(
        target = AppTourTarget.TAB_NOVEL,
        zone = TourAnchorZone.NAV_BAR,
        icon = Icons.AutoMirrored.Filled.MenuBook,
        accent = SettingAccentTeal,
        titleRes = Res.string.tour_novel_title,
        descRes = Res.string.tour_novel_desc,
        highlightRes = listOf(
            Res.string.tour_novel_tag_resume,
            Res.string.tour_novel_tag_watchlist,
            Res.string.tour_novel_tag_ranking,
        ),
        requiredTab = TOUR_TAB_NOVEL,
    ),
    AppTourStep(
        target = AppTourTarget.TAB_ME,
        zone = TourAnchorZone.NAV_BAR,
        icon = Icons.Filled.Person,
        accent = SettingAccentGreen,
        titleRes = Res.string.tour_me_title,
        descRes = Res.string.tour_me_desc,
        highlightRes = listOf(
            Res.string.tour_me_tag_account,
            Res.string.tour_me_tag_translate_privacy,
            Res.string.tour_me_tag_backup_widget,
        ),
    ),
)

private val ILLUST_DETAIL_STEPS = listOf(
    AppTourStep(
        target = AppTourTarget.ILLUST_ACTION_FULLSCREEN,
        zone = TourAnchorZone.BOTTOM_BAR,
        icon = Icons.Filled.Fullscreen,
        accent = SettingAccentViolet,
        titleRes = Res.string.tour_illust_viewer_title,
        descRes = Res.string.tour_illust_viewer_desc,
        highlightRes = listOf(
            Res.string.tour_illust_viewer_tag_fullscreen,
            Res.string.tour_illust_viewer_tag_swipe,
        ),
    ),
    AppTourStep(
        target = AppTourTarget.ILLUST_ACTION_BOOKMARK,
        zone = TourAnchorZone.BOTTOM_BAR,
        icon = Icons.Filled.Favorite,
        accent = SettingAccentPink,
        titleRes = Res.string.tour_illust_bookmark_title,
        descRes = Res.string.tour_illust_bookmark_desc,
        highlightRes = listOf(
            Res.string.tour_illust_bookmark_tag_double_tap,
            Res.string.tour_illust_bookmark_tag_long,
            Res.string.tour_illust_bookmark_tag_related,
        ),
    ),
    AppTourStep(
        target = AppTourTarget.ILLUST_ACTION_DOWNLOAD,
        zone = TourAnchorZone.BOTTOM_BAR,
        icon = Icons.Filled.Download,
        accent = SettingAccentTeal,
        titleRes = Res.string.tour_illust_download_title,
        descRes = Res.string.tour_illust_download_desc,
        highlightRes = listOf(
            Res.string.tour_illust_download_tag_original,
            Res.string.tour_illust_download_tag_gif,
            Res.string.tour_illust_download_tag_pages,
        ),
    ),
)

private val NOVEL_DETAIL_STEPS = listOf(
    AppTourStep(
        target = AppTourTarget.NOVEL_DETAIL_AUTHOR,
        zone = TourAnchorZone.TOP_BAR,
        icon = Icons.AutoMirrored.Filled.MenuBook,
        accent = SettingAccentTeal,
        titleRes = Res.string.tour_novel_detail_read_title,
        descRes = Res.string.tour_novel_detail_read_desc,
        highlightRes = listOf(
            Res.string.tour_novel_detail_read_tag_follow,
            Res.string.tour_novel_detail_read_tag_theme,
            Res.string.tour_novel_detail_read_tag_convert,
        ),
    ),
    AppTourStep(
        target = AppTourTarget.NOVEL_DETAIL_BOOKMARK,
        zone = TourAnchorZone.BOTTOM_BAR,
        icon = Icons.Filled.Favorite,
        accent = SettingAccentPink,
        titleRes = Res.string.tour_novel_detail_bookmark_title,
        descRes = Res.string.tour_novel_detail_bookmark_desc,
        highlightRes = listOf(
            Res.string.tour_tag_private_bookmark,
            Res.string.tour_novel_detail_bookmark_tag_tags,
            Res.string.tour_novel_tag_watchlist,
        ),
    ),
    AppTourStep(
        target = AppTourTarget.NOVEL_DETAIL_DOWNLOAD,
        zone = TourAnchorZone.BOTTOM_BAR,
        icon = Icons.Filled.Download,
        accent = SettingAccentBlue,
        titleRes = Res.string.tour_novel_detail_export_title,
        descRes = Res.string.tour_novel_detail_export_desc,
        highlightRes = listOf(
            Res.string.tour_novel_detail_export_tag_formats,
            Res.string.tour_novel_detail_export_tag_series,
            Res.string.tour_novel_detail_export_tag_local,
        ),
    ),
)

fun tourStepsFor(useRail: Boolean, style: BottomNavBarStyle = BottomNavBarStyle.DOCKED): List<AppTourStep> = buildList {
    addAll(BASE_TOP_STEPS)
    add(when {
        !useRail -> PHONE_NAV_HOME_STEP
        style == BottomNavBarStyle.FLOATING_CAPSULE -> FLOATING_RAIL_STEP
        else -> RAIL_TOGGLE_STEP
    })
    addAll(BASE_NAV_STEPS)
}

fun illustDetailTourSteps(): List<AppTourStep> = ILLUST_DETAIL_STEPS

fun novelDetailTourSteps(): List<AppTourStep> = NOVEL_DETAIL_STEPS

/** 旋转或折叠屏跨越 600dp 阈值时，按目标键恢复步骤索引；手机/平板专属导航步骤互相对映。 */
fun resolveTourStepIndex(steps: List<AppTourStep>, currentTarget: AppTourTarget?): Int {
    if (steps.isEmpty() || currentTarget == null) return 0
    val exact = steps.indexOfFirst { it.target == currentTarget }
    if (exact >= 0) return exact
    val mirrored = when (currentTarget) {
        AppTourTarget.NAV_RAIL_TOGGLE -> AppTourTarget.TAB_HOME
        AppTourTarget.TAB_HOME -> AppTourTarget.NAV_RAIL_TOGGLE
        else -> null
    }
    if (mirrored != null) {
        val mapped = steps.indexOfFirst { it.target == mirrored }
        if (mapped >= 0) return mapped
    }
    return 0
}

/**
 * 登录后实景聚光灯引导宿主（基于 svenjacobs/reveal，driver.js 风格）：
 * 通过 [LocalAppTourRevealState] 跨模块收集主壳与各主 Tab 真实控件坐标，
 * 支持自动切换至「作品 / 小说」页签高亮页内控件、横竖屏/分屏切换续播与跳过。
 */
@Composable
fun AppTourHost(
    active: Boolean,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    onRequireTab: (String) -> Unit = {},
    content: @Composable () -> Unit,
) {
    val useRail = currentWindowSizeClass().useRail()
    val style = LocalBottomNavBarStyle.current
    val steps = remember(useRail, style) { tourStepsFor(useRail, style) }
    SpotlightTourHost(
        active = active,
        steps = steps,
        useRail = useRail,
        onFinish = onFinish,
        onRequireTab = onRequireTab,
        initialDelayMs = 240L,
        finishWhenMissing = true,
        modifier = modifier,
        content = content,
    )
}

@Composable
fun WorkTour(novel: Boolean, allowed: Boolean = true, content: @Composable () -> Unit) {
    val tours = LocalReaderTours.current
    val tour = if (novel) Tour.NOVEL else Tour.ILLUST
    DetailTourHost(
        steps = remember(novel) { if (novel) novelDetailTourSteps() else illustDetailTourSteps() },
        active = allowed && tours.visible(tour),
        onFinish = { tours.finish(tour) },
        modifier = Modifier,
        content = content,
    )
}

@Composable
private fun DetailTourHost(
    steps: List<AppTourStep>,
    active: Boolean,
    onFinish: () -> Unit,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    SpotlightTourHost(
        active = active,
        steps = steps,
        useRail = currentWindowSizeClass().useRail(),
        onFinish = onFinish,
        initialDelayMs = 380L,
        finishWhenMissing = false,
        modifier = modifier,
        content = content,
    )
}

@Composable
private fun SpotlightTourHost(
    active: Boolean,
    steps: List<AppTourStep>,
    useRail: Boolean,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier,
    onRequireTab: (String) -> Unit = {},
    initialDelayMs: Long = 240L,
    // 详情页数据异步加载：未等到目标时保持等待而非误标记为已完成
    finishWhenMissing: Boolean = true,
    content: @Composable () -> Unit,
) {
    val revealState = rememberRevealState()
    val scope = rememberCoroutineScope()
    val haptic = rememberHapticCue()
    var currentTarget by rememberSaveable { mutableStateOf<AppTourTarget?>(null) }
    var lastRequestedTab by rememberSaveable { mutableStateOf<String?>(null) }
    var moveJob by remember { mutableStateOf<Job?>(null) }
    val stepIndex = remember(steps, currentTarget) { resolveTourStepIndex(steps, currentTarget) }

    suspend fun resetTour(hideOverlay: Boolean = true, notifyFinish: Boolean = false) {
        currentTarget = null
        lastRequestedTab = null
        if (hideOverlay) revealState.hide()
        if (notifyFinish) onFinish()
    }

    fun finishTour() {
        moveJob?.cancel()
        moveJob = scope.launch { resetTour(notifyFinish = true) }
    }

    suspend fun revealStepIfPossible(step: AppTourStep): Boolean {
        val requiredTab = step.requiredTab
        val switchedTab = requiredTab != null && requiredTab != lastRequestedTab
        if (requiredTab != null) {
            lastRequestedTab = requiredTab
            onRequireTab(requiredTab)
        }
        // 页内目标切换 Tab 后等待 KeepAliveTabContainer 过渡落定，避免挖孔落在位移动画中途
        if (switchedTab && step.zone != TourAnchorZone.NAV_BAR) {
            delay(260)
        }
        val attempts = if (switchedTab || step.zone == TourAnchorZone.TOP_BAR) 12 else 4
        repeat(attempts) { attempt ->
            if (revealState.containsRevealable(step.target) && revealState.tryReveal(step.target)) {
                currentTarget = step.target
                return true
            }
            if (attempt < attempts - 1) delay(50)
        }
        return false
    }

    fun moveToStep(targetIndex: Int) {
        moveJob?.cancel()
        moveJob = scope.launch {
            val direction = if (targetIndex >= stepIndex) 1 else -1
            var idx = targetIndex
            while (idx in steps.indices) {
                if (revealStepIfPossible(steps[idx])) {
                    return@launch
                }
                idx += direction
            }
            resetTour(notifyFinish = true)
        }
    }

    fun goNext() {
        haptic(PixivHaptics.HapticCue.SELECT)
        if (stepIndex < steps.lastIndex) {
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

    LaunchedEffect(active, useRail, steps) {
        moveJob?.cancel()
        if (!active || steps.isEmpty()) {
            resetTour()
            return@LaunchedEffect
        }
        val desiredIndex = resolveTourStepIndex(steps, currentTarget)
        val desiredStep = steps[desiredIndex]
        desiredStep.requiredTab?.let { tab ->
            lastRequestedTab = tab
            onRequireTab(tab)
        }
        delay(initialDelayMs)
        if (finishWhenMissing) {
            repeat(20) {
                if (revealState.containsRevealable(desiredStep.target) &&
                    revealState.tryReveal(desiredStep.target)
                ) {
                    currentTarget = desiredStep.target
                    return@LaunchedEffect
                }
                delay(60)
            }
            val fallbackIndex = steps.indexOfFirst { revealState.containsRevealable(it.target) }
            if (fallbackIndex >= 0 && revealState.tryReveal(steps[fallbackIndex].target)) {
                currentTarget = steps[fallbackIndex].target
            } else {
                // 从未展示过时不误标为已完成，待下次布局就绪再触发
                resetTour(hideOverlay = false, notifyFinish = false)
            }
        } else {
            // 详情页需等真实正文与底栏挂载后才触发，有限等待避免加载失败时无限空转
            val gateTarget = steps.last().target
            repeat(66) {
                if (!active) return@LaunchedEffect
                if (revealState.containsRevealable(gateTarget) &&
                    revealState.containsRevealable(desiredStep.target)
                ) {
                    delay(120)
                    if (revealState.tryReveal(desiredStep.target)) {
                        currentTarget = desiredStep.target
                        return@LaunchedEffect
                    }
                }
                delay(120)
            }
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
                val index = steps.indexOfFirst { it.target == target }
                if (index < 0) return@Reveal
                val step = steps[index]
                TourPopoverBalloon(
                    step = step,
                    stepIndex = index,
                    totalSteps = steps.size,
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

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3ExpressiveApi::class)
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
    val haptic = rememberHapticCue()
    // anchorToReveal=true 让箭头始终指向目标中心（通知图标靠右或侧栏项靠上下边缘时气泡避让后仍对准目标）
    val (alignModifier, arrow) = when {
        step.zone == TourAnchorZone.TOP_BAR -> Pair(
            Modifier.align(RevealOverlayArrangement.Bottom),
            Arrow.top(anchorToReveal = true),
        )
        step.zone != TourAnchorZone.BOTTOM_BAR && useRail -> Pair(
            Modifier.align(RevealOverlayArrangement.End),
            Arrow.start(anchorToReveal = true),
        )
        else -> Pair(
            Modifier.align(RevealOverlayArrangement.Top),
            Arrow.bottom(anchorToReveal = true),
        )
    }
    val maxBalloonWidth = if (useRail) 376.dp else 328.dp
    val accent = resolveAccent(step.accent)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val pillAlpha = if (dark) 0.14f else 0.10f
    val denseDots = totalSteps > 8
    val dotSpacing = if (denseDots) 4.dp else 5.dp
    val dotHeight = if (denseDots) 5.dp else 6.dp
    val dotActiveWidth = if (denseDots) 14.dp else 16.dp
    val dotIdleWidth = if (denseDots) 5.dp else 6.dp
    val dotSpatialSpec = MaterialTheme.motionScheme.fastSpatialSpec<androidx.compose.ui.unit.Dp>()

    Balloon(
        arrow = arrow,
        backgroundColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        cornerRadius = 20.dp,
        elevation = 8.dp,
        modifier = alignModifier
            .padding(horizontal = Spacing.md, vertical = Spacing.sm)
            .widthIn(max = maxBalloonWidth),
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
                AccentIconBadge(
                    icon = step.icon,
                    accent = step.accent,
                    size = Sizes.s36,
                    cornerRadius = 10.dp,
                    iconSize = Sizes.s18,
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = Spacing.smPlus),
                ) {
                    Text(
                        text = stringResource(step.titleRes),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(Res.string.tour_step_counter, stepIndex + 1, totalSteps),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Medium,
                        color = accent,
                    )
                }
                TextButton(
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onSkip()
                    },
                    contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 0.dp),
                ) {
                    Text(
                        text = stringResource(Res.string.onboarding_skip),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(Spacing.smPlus))

            Text(
                text = stringResource(step.descRes),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (step.highlightRes.isNotEmpty()) {
                Spacer(Modifier.height(Spacing.smPlus))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    step.highlightRes.forEach { tagRes ->
                        Text(
                            text = stringResource(tagRes),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium,
                            color = accent,
                            modifier = Modifier
                                .clip(AppShapes.pill)
                                .background(accent.copy(alpha = pillAlpha))
                                .padding(horizontal = Spacing.sm, vertical = 3.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(Spacing.md))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(dotSpacing)) {
                    repeat(totalSteps) { dotIdx ->
                        val selected = dotIdx == stepIndex
                        val dotWidth by animateDpAsState(
                            targetValue = if (selected) dotActiveWidth else dotIdleWidth,
                            animationSpec = dotSpatialSpec,
                            label = "tour_dot_$dotIdx",
                        )
                        Box(
                            modifier = Modifier
                                .height(dotHeight)
                                .width(dotWidth)
                                .clip(CircleShape)
                                .background(
                                    if (selected) accent
                                    else MaterialTheme.colorScheme.outlineVariant,
                                ),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (stepIndex > 0) {
                    val prevInteraction = remember { MutableInteractionSource() }
                    TextButton(
                        onClick = onPrevious,
                        interactionSource = prevInteraction,
                        modifier = Modifier.pressScale(prevInteraction),
                        contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 0.dp),
                    ) {
                        Text(
                            text = stringResource(Res.string.tour_prev),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                    Spacer(Modifier.width(Spacing.xs))
                }
                val nextInteraction = remember { MutableInteractionSource() }
                Button(
                    onClick = onNext,
                    interactionSource = nextInteraction,
                    modifier = Modifier.pressScale(nextInteraction),
                    shape = AppShapes.pill,
                    contentPadding = PaddingValues(horizontal = Spacing.lg, vertical = Spacing.xs),
                ) {
                    Text(
                        text = stringResource(
                            if (stepIndex == totalSteps - 1) Res.string.tour_done else Res.string.onboarding_next,
                        ),
                        style = MaterialTheme.typography.labelLarge,
                    )
                }
            }
        }
    }
}
