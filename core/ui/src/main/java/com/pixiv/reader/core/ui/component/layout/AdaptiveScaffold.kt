package com.pixiv.reader.core.ui.component.layout

import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.AppShapes
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationItemColors
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.common.ui.WindowSizeClass
import com.pixiv.reader.core.common.ui.classifyWindowWidth
import com.pixiv.reader.core.common.ui.useRail
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome
import com.pixiv.reader.core.ui.component.feedback.AppTourTarget
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.svenjacobs.reveal.RevealShape
import com.pixiv.reader.core.ui.theme.LocalColorStyleEnabled
import com.pixiv.reader.core.ui.theme.resolveAccent
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 自适应导航项；[accent] 为 [Color.Unspecified] 或关闭彩色风格时经 [resolveAccent] 回退 primary。 */
data class AdaptiveNavItem(
    val route: String,
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector = icon,
    val accent: Color = Color.Unspecified,
    val tourTarget: AppTourTarget? = null,
)

@Composable
fun currentWindowSizeClass(): WindowSizeClass =
    classifyWindowWidth(LocalConfiguration.current.screenWidthDp)

/**
 * 手机端覆盖底栏为可滚动列表预留的恒定底部净空（不含系统导航栏 inset）。
 * 显隐期间保持恒定，避免动态改 `contentPadding` 触发瀑布流/列表重排抖动；侧栏及隐藏底栏页为 `0.dp`。
 */
val LocalNavBarBottomPadding = compositionLocalOf { 0.dp }

/** 手机端底栏样式，由 MainActivity 依 `UserPreferences.bottomNavBarStyle` 注入。 */
val LocalBottomNavBarStyle = staticCompositionLocalOf { BottomNavBarStyle.DOCKED }

internal fun computeNavBarBottomPadding(
    useRail: Boolean,
    showBottomBar: Boolean,
    style: BottomNavBarStyle,
): Dp = when {
    useRail || !showBottomBar -> 0.dp
    style == BottomNavBarStyle.DOCKED -> NavBarHeight
    style == BottomNavBarStyle.FLOATING_CAPSULE -> FloatingNavBarHeight + FloatingNavBottomMargin
    else -> NavBarHeight
}

/**
 * 仅观察 [NestedScrollConnection.onPostScroll] 的 `consumed.y`，避免不可滚动页或触底过冲误隐藏；
 * 隐藏态在顶部继续下拉（`consumed.y == 0f && available.y > 0f`）时用 `available.y` 呼出。
 */
@Stable
class BottomBarAutoHideController(
    private val hideThresholdPx: Float,
    private val showThresholdPx: Float,
) {
    var isVisible by mutableStateOf(true)
        private set

    private var accumulatedDeltaY = 0f

    fun show() {
        isVisible = true
        accumulatedDeltaY = 0f
    }

    fun onScrollDelta(consumedY: Float, availableY: Float) {
        val delta = when {
            consumedY != 0f -> consumedY
            !isVisible && availableY > 0f -> availableY
            else -> return
        }

        // 滚动方向反转时先清零累积量，防止反向微抖叠加旧方向残余值误判
        if ((delta < 0f && accumulatedDeltaY > 0f) || (delta > 0f && accumulatedDeltaY < 0f)) {
            accumulatedDeltaY = 0f
        }
        accumulatedDeltaY += delta

        if (isVisible && accumulatedDeltaY <= -hideThresholdPx) {
            isVisible = false
            accumulatedDeltaY = 0f
        } else if (!isVisible && accumulatedDeltaY >= showThresholdPx) {
            isVisible = true
            accumulatedDeltaY = 0f
        }
    }

    val connection: NestedScrollConnection = object : NestedScrollConnection {
        override fun onPostScroll(
            consumed: Offset,
            available: Offset,
            source: NestedScrollSource,
        ): Offset {
            onScrollDelta(consumedY = consumed.y, availableY = available.y)
            return Offset.Zero
        }
    }
}

@Composable
fun rememberBottomBarAutoHideController(
    hideThreshold: Dp = 40.dp,
    showThreshold: Dp = 24.dp,
): BottomBarAutoHideController {
    val density = LocalDensity.current
    return remember(density, hideThreshold, showThreshold) {
        BottomBarAutoHideController(
            hideThresholdPx = with(density) { hideThreshold.toPx() },
            showThresholdPx = with(density) { showThreshold.toPx() },
        )
    }
}

/**
 * 主壳自适应导航：Compact 走覆盖式底栏（滚动自动显隐，通过 [LocalNavBarBottomPadding] 预留恒定净空），
 * Medium+ 走左侧 [WideNavigationRail]；[content] 固定接收 `PaddingValues(0.dp)`。
 */
@Composable
fun AdaptiveNavScaffold(
    items: List<AdaptiveNavItem>,
    selectedRoute: String?,
    onSelect: (String) -> Unit,
    showBottomBar: Boolean = true,
    keepBottomBarVisible: Boolean = false,
    navBarStyle: BottomNavBarStyle = LocalBottomNavBarStyle.current,
    content: @Composable (PaddingValues) -> Unit,
) {
    val size = currentWindowSizeClass()
    val useRail = size.useRail()
    val haptic = rememberHapticCue()
    val autoHideController = rememberBottomBarAutoHideController()

    LaunchedEffect(selectedRoute, showBottomBar, navBarStyle, keepBottomBarVisible) {
        autoHideController.show()
    }

    var barHeightPx by remember { mutableIntStateOf(0) }
    val hiddenFraction by animateFloatAsState(
        targetValue = if (keepBottomBarVisible || autoHideController.isVisible) 0f else 1f,
        animationSpec = MaterialTheme.motionScheme.fastSpatialSpec(),
        label = "navBarAutoHide",
    )
    val navBottomPadding = computeNavBarBottomPadding(
        useRail = useRail,
        showBottomBar = showBottomBar,
        style = navBarStyle,
    )

    CompositionLocalProvider(LocalNavBarBottomPadding provides navBottomPadding) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 刻意不调用 consumeWindowInsets，避免手机端覆盖模式下子页面拿不到真实 navigationBars inset 而被手势条遮挡
            Row(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = useRail && showBottomBar,
                    modifier = Modifier.heroReturnChrome(),
                    enter = expandHorizontally(expandFrom = Alignment.Start) + fadeIn(),
                    exit = shrinkHorizontally(shrinkTowards = Alignment.Start) + fadeOut(),
                ) {
                val railState = rememberWideNavigationRailState()
                val railScope = rememberCoroutineScope()
                WideNavigationRail(
                    state = railState,
                    modifier = Modifier.fillMaxHeight(),
                    header = {
                        IconButton(
                            onClick = { railScope.launch { railState.toggle() } },
                            modifier = Modifier.appTourTarget(
                                target = AppTourTarget.NAV_RAIL_TOGGLE,
                                shape = RevealShape.Circle,
                                padding = PaddingValues(4.dp),
                            ),
                        ) {
                            Icon(Icons.Filled.Menu, contentDescription = null)
                        }
                    },
                ) {
                    val railExpanded = railState.targetValue == WideNavigationRailValue.Expanded
                    val colorStyle = LocalColorStyleEnabled.current
                    val scheme = MaterialTheme.colorScheme
                    items.forEach { item ->
                        val selected = selectedRoute == item.route
                        val navColors = if (colorStyle) {
                            val railAccent = resolveAccent(
                                if (item.accent == Color.Unspecified) scheme.primary else item.accent,
                            )
                            NavigationItemColors(
                                selectedIconColor = railAccent,
                                selectedTextColorTopIconPosition = railAccent,
                                selectedTextColorStartIconPosition = railAccent,
                                selectedIndicatorColor = railAccent.copy(alpha = 0.16f),
                                unselectedIconColor = scheme.onSurfaceVariant,
                                unselectedTextColor = scheme.onSurfaceVariant,
                                disabledIconColor = scheme.onSurfaceVariant.copy(alpha = 0.38f),
                                disabledTextColor = scheme.onSurfaceVariant.copy(alpha = 0.38f),
                            )
                        } else {
                            NavigationItemColors(
                                selectedIconColor = scheme.onSecondaryContainer,
                                selectedTextColorTopIconPosition = scheme.onSurface,
                                selectedTextColorStartIconPosition = scheme.onSurface,
                                selectedIndicatorColor = scheme.secondaryContainer,
                                unselectedIconColor = scheme.onSurfaceVariant,
                                unselectedTextColor = scheme.onSurfaceVariant,
                                disabledIconColor = scheme.onSurfaceVariant.copy(alpha = 0.38f),
                                disabledTextColor = scheme.onSurfaceVariant.copy(alpha = 0.38f),
                            )
                        }
                        val tourModifier = item.tourTarget?.let { target ->
                            Modifier.appTourTarget(
                                target = target,
                                shape = RevealShape.RoundRect(16.dp),
                                padding = PaddingValues(4.dp),
                            )
                        } ?: Modifier
                        WideNavigationRailItem(
                            modifier = tourModifier,
                            selected = selected,
                            onClick = {
                                if (!selected) {
                                    haptic(PixivHaptics.HapticCue.SELECT)
                                }
                                onSelect(item.route)
                            },
                            icon = {
                                Icon(
                                    imageVector = if (selected) item.selectedIcon else item.icon,
                                    contentDescription = item.label,
                                )
                            },
                            label = { Text(item.label) },
                            railExpanded = railExpanded,
                            colors = navColors,
                        )
                    }
                }
            }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxSize()
                        .then(
                            if (!useRail && showBottomBar) {
                                Modifier.nestedScroll(autoHideController.connection)
                            } else {
                                Modifier
                            },
                        ),
                ) {
                    content(PaddingValues(0.dp))
                }
            }

            val navBarEnterSpec = MaterialTheme.motionScheme.fastSpatialSpec<IntOffset>()
            val navBarFadeInSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
            val navBarScaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
            AnimatedVisibility(
                visible = !useRail && showBottomBar,
                modifier = Modifier.align(Alignment.BottomCenter).heroReturnChrome(),
                enter = slideInVertically(animationSpec = navBarEnterSpec) { it } +
                    fadeIn(animationSpec = navBarFadeInSpec),
                exit = slideOutVertically(animationSpec = navBarEnterSpec) { it } +
                    fadeOut(animationSpec = navBarFadeInSpec),
            ) {
                AnimatedContent(
                    targetState = navBarStyle,
                    transitionSpec = {
                        (fadeIn(animationSpec = navBarFadeInSpec) +
                            scaleIn(initialScale = 0.96f, animationSpec = navBarScaleSpec)) togetherWith
                            fadeOut(animationSpec = navBarFadeInSpec)
                    },
                    label = "navBarStyleSwitch",
                ) { style ->
                    val barModifier = Modifier
                        .onSizeChanged { if (style == navBarStyle) barHeightPx = it.height }
                        .graphicsLayer {
                            val rawTranslationY = barHeightPx * hiddenFraction
                            // 贴边栏限制下限 0 避免 fastSpatialSpec 回弹时底缘短暂悬空露缝；悬浮胶囊保留自然弹性
                            translationY = if (style == BottomNavBarStyle.DOCKED) {
                                rawTranslationY.coerceAtLeast(0f)
                            } else {
                                rawTranslationY
                            }
                            alpha = (1f - hiddenFraction).coerceIn(0f, 1f)
                        }
                    when (style) {
                        BottomNavBarStyle.DOCKED -> SlidingIndicatorNavigationBar(
                            items = items,
                            selectedRoute = selectedRoute,
                            onSelect = onSelect,
                            haptic = haptic,
                            modifier = barModifier,
                        )
                        BottomNavBarStyle.FLOATING_CAPSULE -> FloatingCapsuleNavigationBar(
                            items = items,
                            selectedRoute = selectedRoute,
                            onSelect = onSelect,
                            haptic = haptic,
                            modifier = barModifier,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NavBarIcon(
    selected: Boolean,
    icon: ImageVector,
    selectedIcon: ImageVector,
    label: String,
    tint: Color,
) {
    // 组合期捕获动效规格：AnimatedContent 的 transitionSpec 不在组合上下文求值
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val effectsSpec = MaterialTheme.motionScheme.fastEffectsSpec<Float>()
    val scale by animateFloatAsState(
        targetValue = if (selected) 1f else 0.82f,
        animationSpec = spatialSpec,
        label = "navBarIconScale",
    )
    val iconAlpha by animateFloatAsState(
        targetValue = if (selected) 1f else 0.86f,
        animationSpec = effectsSpec,
        label = "navBarIconAlpha",
    )
    AnimatedContent(
        targetState = selected,
        transitionSpec = {
            fadeIn(animationSpec = effectsSpec) togetherWith fadeOut(animationSpec = effectsSpec)
        },
        label = "navBarIcon",
        modifier = Modifier.graphicsLayer {
            scaleX = scale
            scaleY = scale
            alpha = iconAlpha
        },
    ) { isSelected ->
        Icon(
            imageVector = if (isSelected) selectedIcon else icon,
            contentDescription = label,
            tint = tint,
        )
    }
}

private const val NAV_BAR_MAX_OVERSCROLL = 0.14f
private const val NAV_BAR_FLING_VELOCITY_THRESHOLD = 1.8f
private const val NAV_BAR_MAX_FLING_VELOCITY = 12f
private const val NAV_BAR_GRAB_RADIUS = 0.6f

internal fun navBarPointerToIndex(xPx: Float, itemWidthPx: Float): Float =
    if (itemWidthPx <= 0f) 0f else (xPx / itemWidthPx) - 0.5f

internal fun applyNavBarRubberBand(
    rawIndex: Float,
    maxIndex: Int,
    maxOverscroll: Float = NAV_BAR_MAX_OVERSCROLL,
): Float {
    if (maxIndex <= 0) return 0f
    val upper = maxIndex.toFloat()
    return when {
        rawIndex < 0f -> {
            val excess = -rawIndex
            val scaled = excess * 0.45f
            -(maxOverscroll * scaled / (scaled + maxOverscroll))
        }
        rawIndex > upper -> {
            val excess = rawIndex - upper
            val scaled = excess * 0.45f
            upper + (maxOverscroll * scaled / (scaled + maxOverscroll))
        }
        else -> rawIndex
    }
}

internal fun resolveNavBarSnapIndex(
    currentIndex: Float,
    velocityItemsPerSec: Float,
    itemCount: Int,
    velocityThreshold: Float = NAV_BAR_FLING_VELOCITY_THRESHOLD,
): Int {
    if (itemCount <= 0) return -1
    if (itemCount == 1) return 0
    val lastIndex = itemCount - 1
    val clamped = currentIndex.coerceIn(0f, lastIndex.toFloat())
    val target = when {
        velocityItemsPerSec >= velocityThreshold -> floor(clamped).toInt() + 1
        velocityItemsPerSec <= -velocityThreshold -> ceil(clamped).toInt() - 1
        else -> clamped.roundToInt()
    }
    return target.coerceIn(0, lastIndex)
}

internal fun interpolateNavIndicatorColor(
    position: Float,
    colors: List<Color>,
): Color {
    if (colors.isEmpty()) return Color.Transparent
    val clamped = position.coerceIn(0f, colors.lastIndex.toFloat())
    val lower = floor(clamped).toInt()
    val upper = ceil(clamped).toInt().coerceAtMost(colors.lastIndex)
    val fraction = clamped - lower
    return lerp(colors[lower], colors[upper], fraction)
}

@Stable
private class NavBarSliderState(initialIndex: Int) {
    val position = Animatable(initialIndex.coerceAtLeast(0).toFloat())
    var isDragging by mutableStateOf(false)
    var lastHapticIndex by mutableIntStateOf(initialIndex)
    // 松手切页到外部 selectedRoute 生效前的 1 帧占位，避免图标高亮先回弹再跳回目标页
    var pendingTargetIndex by mutableIntStateOf(-1)
    private var motionJob: Job? = null

    fun snapTo(scope: CoroutineScope, target: Float) {
        motionJob?.cancel()
        motionJob = scope.launch { position.snapTo(target) }
    }

    fun animateTo(
        scope: CoroutineScope,
        target: Float,
        spec: AnimationSpec<Float>,
        initialVelocity: Float = 0f,
        clearPendingOnEnd: Boolean = false,
    ) {
        motionJob?.cancel()
        motionJob = scope.launch {
            try {
                position.animateTo(
                    targetValue = target,
                    animationSpec = spec,
                    initialVelocity = initialVelocity,
                )
            } finally {
                if (clearPendingOnEnd) pendingTargetIndex = -1
            }
        }
    }
}

@Composable
private fun rememberNavBarSliderState(
    selectedIndex: Int,
    itemCount: Int,
    spatialSpec: AnimationSpec<Float>,
    haptic: (PixivHaptics.HapticCue) -> Unit,
): Pair<NavBarSliderState, Int> {
    val scope = rememberCoroutineScope()
    val state = remember { NavBarSliderState(selectedIndex) }
    val selectedIndexState = rememberUpdatedState(selectedIndex)

    LaunchedEffect(selectedIndex) {
        state.pendingTargetIndex = -1
        if (selectedIndex >= 0 && !state.isDragging) {
            val target = selectedIndex.toFloat()
            if (state.position.targetValue != target) {
                state.animateTo(scope, target, spatialSpec)
            }
        }
    }

    val highlightedIndex by remember(itemCount) {
        derivedStateOf {
            when {
                itemCount <= 0 -> -1
                state.isDragging -> state.position.value.roundToInt().coerceIn(0, itemCount - 1)
                state.pendingTargetIndex in 0 until itemCount -> state.pendingTargetIndex
                else -> selectedIndexState.value
            }
        }
    }

    LaunchedEffect(state.isDragging, highlightedIndex) {
        if (state.isDragging && highlightedIndex >= 0 && highlightedIndex != state.lastHapticIndex) {
            state.lastHapticIndex = highlightedIndex
            haptic(PixivHaptics.HapticCue.SELECT)
        }
    }

    return state to highlightedIndex
}

@Composable
private fun rememberNavBarScrubModifier(
    sliderState: NavBarSliderState,
    items: List<AdaptiveNavItem>,
    selectedIndex: Int,
    itemWidthPx: Float,
    spatialSpec: AnimationSpec<Float>,
    onSelect: (String) -> Unit,
    haptic: (PixivHaptics.HapticCue) -> Unit,
): Modifier {
    val scope = rememberCoroutineScope()
    val currentItems by rememberUpdatedState(items)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val currentItemWidthPx by rememberUpdatedState(itemWidthPx)
    val currentSpatialSpec by rememberUpdatedState(spatialSpec)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentHaptic by rememberUpdatedState(haptic)

    // 统一在容器层分流点按与横向拖拽：避免子项 clickable 在横滑后仍收到未消费 Up 误触发回顶
    return Modifier.pointerInput(sliderState) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val widthPx = currentItemWidthPx
            val navItems = currentItems
            val count = navItems.size
            if (widthPx <= 0f || count == 0) return@awaitEachGesture

            val touchSlop = viewConfiguration.touchSlop
            val velocityTracker = VelocityTracker()
            velocityTracker.addPointerInputChange(down)

            var dragged = false
            var cancelled = false
            var totalDx = 0f
            var totalDy = 0f
            var grabOffset = 0f
            var latestPos = sliderState.position.value
            var lastUpPos = down.position

            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || change.isConsumed) {
                    cancelled = true
                    break
                }
                if (!change.pressed) {
                    lastUpPos = change.position
                    if (dragged) change.consume()
                    break
                }
                val delta = change.positionChange()
                totalDx += delta.x
                totalDy += delta.y
                velocityTracker.addPointerInputChange(change)

                if (!dragged) {
                    if (count > 1 && abs(totalDx) > touchSlop && abs(totalDx) > abs(totalDy)) {
                        dragged = true
                        val downIndex = navBarPointerToIndex(down.position.x, widthPx)
                        val currentPos = sliderState.position.value
                        // 落在滑块附近保留锚点实现零跳变抓拖，落在其他项直接跟指滑动
                        grabOffset = if (abs(downIndex - currentPos) <= NAV_BAR_GRAB_RADIUS) {
                            currentPos - downIndex
                        } else {
                            0f
                        }
                        sliderState.lastHapticIndex = currentSelectedIndex.coerceIn(0, count - 1)
                        sliderState.isDragging = true
                        latestPos = applyNavBarRubberBand(
                            rawIndex = navBarPointerToIndex(change.position.x, widthPx) + grabOffset,
                            maxIndex = count - 1,
                        )
                        sliderState.snapTo(scope, latestPos)
                        change.consume()
                    } else if (abs(totalDy) > touchSlop) {
                        cancelled = true
                        break
                    }
                } else {
                    change.consume()
                    latestPos = applyNavBarRubberBand(
                        rawIndex = navBarPointerToIndex(change.position.x, widthPx) + grabOffset,
                        maxIndex = count - 1,
                    )
                    sliderState.snapTo(scope, latestPos)
                }
            }

            if (dragged) {
                if (cancelled) {
                    sliderState.isDragging = false
                    val fallback = currentSelectedIndex.coerceIn(0, count - 1).toFloat()
                    sliderState.animateTo(scope, fallback, currentSpatialSpec)
                } else {
                    val rawVelocity = velocityTracker.calculateVelocity().x / widthPx
                    val targetIndex = resolveNavBarSnapIndex(
                        currentIndex = latestPos,
                        velocityItemsPerSec = rawVelocity,
                        itemCount = count,
                    )
                    val isTabSwitch = targetIndex != currentSelectedIndex
                    if (isTabSwitch) {
                        sliderState.pendingTargetIndex = targetIndex
                    }
                    sliderState.isDragging = false
                    sliderState.animateTo(
                        scope = scope,
                        target = targetIndex.toFloat(),
                        spec = currentSpatialSpec,
                        initialVelocity = rawVelocity.coerceIn(-NAV_BAR_MAX_FLING_VELOCITY, NAV_BAR_MAX_FLING_VELOCITY),
                        clearPendingOnEnd = true,
                    )
                    if (isTabSwitch) {
                        if (targetIndex != sliderState.lastHapticIndex) {
                            sliderState.lastHapticIndex = targetIndex
                            currentHaptic(PixivHaptics.HapticCue.SELECT)
                        }
                        currentOnSelect(navItems[targetIndex].route)
                    }
                }
            } else if (!cancelled) {
                val insideBar = lastUpPos.x in 0f..size.width.toFloat() &&
                    lastUpPos.y in 0f..size.height.toFloat()
                if (insideBar) {
                    val tappedIndex = (lastUpPos.x / widthPx).toInt().coerceIn(0, count - 1)
                    // 重复点当前页签只做回顶，不响触觉
                    if (tappedIndex != currentSelectedIndex) {
                        currentHaptic(PixivHaptics.HapticCue.SELECT)
                    }
                    currentOnSelect(navItems[tappedIndex].route)
                }
            }
        }
    }
}

@Composable
private fun rememberNavIndicatorColors(
    items: List<AdaptiveNavItem>,
    colorStyle: Boolean,
): List<Color> {
    val colorScheme = MaterialTheme.colorScheme
    return items.map { item ->
        if (colorStyle) {
            resolveAccent(
                if (item.accent == Color.Unspecified) colorScheme.primary else item.accent,
            ).copy(alpha = 0.16f)
        } else {
            colorScheme.secondaryContainer
        }
    }
}

/** 自绘贴边底栏：整栏唯一滑块支持点按跨项弹性位移与按住跟手横滑预览。 */
@Composable
private fun SlidingIndicatorNavigationBar(
    items: List<AdaptiveNavItem>,
    selectedRoute: String?,
    onSelect: (String) -> Unit,
    haptic: (PixivHaptics.HapticCue) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val colorScheme = MaterialTheme.colorScheme
    val colorStyle = LocalColorStyleEnabled.current
    val selectedIndex = items.indexOfFirst { it.route == selectedRoute }
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val dragScaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val density = LocalDensity.current

    val (sliderState, highlightedIndex) = rememberNavBarSliderState(
        selectedIndex = selectedIndex,
        itemCount = items.size,
        spatialSpec = spatialSpec,
        haptic = haptic,
    )
    val dragScaleProgress = animateFloatAsState(
        targetValue = if (sliderState.isDragging) 1f else 0f,
        animationSpec = dragScaleSpec,
        label = "dockedNavDragScale",
    )
    val indicatorColors = rememberNavIndicatorColors(items, colorStyle)

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = colorScheme.surfaceContainer,
        shadowElevation = 3.dp,
    ) {
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(0.5.dp)
                    .background(colorScheme.outlineVariant.copy(alpha = 0.35f))
                    .align(Alignment.TopCenter),
            )
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(NavigationBarDefaults.windowInsets),
            ) {
                val itemWidth = maxWidth / items.size
                val itemWidthPx = with(density) { itemWidth.toPx() }
                val indicatorWidth = NavIndicatorWidth
                val baseOffsetPx = with(density) { ((itemWidth - indicatorWidth) / 2).toPx() }
                val scrubModifier = rememberNavBarScrubModifier(
                    sliderState = sliderState,
                    items = items,
                    selectedIndex = selectedIndex,
                    itemWidthPx = itemWidthPx,
                    spatialSpec = spatialSpec,
                    onSelect = onSelect,
                    haptic = haptic,
                )

                Box(modifier = Modifier.fillMaxWidth().then(scrubModifier)) {
                    if (selectedIndex >= 0 || sliderState.isDragging) {
                        Box(
                            modifier = Modifier
                                .padding(top = NavIndicatorTopPadding)
                                .size(width = indicatorWidth, height = NavIndicatorHeight)
                                .graphicsLayer {
                                    translationX = baseOffsetPx + sliderState.position.value * itemWidthPx
                                    val scaleProgress = dragScaleProgress.value
                                    scaleX = 1f + 0.08f * scaleProgress
                                    scaleY = 1f + 0.06f * scaleProgress
                                }
                                .drawBehind {
                                    val color = interpolateNavIndicatorColor(
                                        position = sliderState.position.value,
                                        colors = indicatorColors,
                                    )
                                    val radius = size.height / 2f
                                    drawRoundRect(
                                        color = color,
                                        cornerRadius = CornerRadius(radius, radius),
                                    )
                                },
                        )
                    }

                    Row(modifier = Modifier.fillMaxWidth()) {
                        items.forEachIndexed { index, item ->
                            val semanticSelected = item.route == selectedRoute
                            val visualSelected = index == highlightedIndex
                            val selectedIconTint: Color
                            val selectedLabelTint: Color
                            if (colorStyle) {
                                val accent = resolveAccent(
                                    if (item.accent == Color.Unspecified) colorScheme.primary else item.accent,
                                )
                                selectedIconTint = accent
                                selectedLabelTint = accent
                            } else {
                                selectedIconTint = colorScheme.onSecondaryContainer
                                selectedLabelTint = colorScheme.onSurface
                            }
                            val tourModifier = item.tourTarget?.let { target ->
                                Modifier.appTourTarget(
                                    target = target,
                                    shape = RevealShape.RoundRect(16.dp),
                                    padding = PaddingValues(horizontal = 2.dp, vertical = 2.dp),
                                )
                            } ?: Modifier
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(NavBarHeight)
                                    .then(tourModifier)
                                    .semantics(mergeDescendants = true) {
                                        selected = semanticSelected
                                        role = Role.Tab
                                        onClick {
                                            if (!semanticSelected) {
                                                haptic(PixivHaptics.HapticCue.SELECT)
                                            }
                                            onSelect(item.route)
                                            true
                                        }
                                    }
                                    .padding(top = NavIndicatorTopPadding),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Top,
                            ) {
                                Box(
                                    modifier = Modifier.height(NavIndicatorHeight),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    NavBarIcon(
                                        selected = visualSelected,
                                        icon = item.icon,
                                        selectedIcon = item.selectedIcon,
                                        label = item.label,
                                        tint = if (visualSelected) selectedIconTint else colorScheme.onSurfaceVariant,
                                    )
                                }
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (visualSelected) selectedLabelTint else colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = Spacing.xxs),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal val NavBarHeight = 64.dp
private val NavIndicatorWidth = 56.dp
private val NavIndicatorHeight = 32.dp
private val NavIndicatorTopPadding = 6.dp

/**
 * 悬浮胶囊底栏：外层透明定位盒不挂点击让两侧空白透传底层列表；
 * 64dp 外胶囊配 4dp 内边距使滑块圆角（28dp）与外缘（32dp）严格同心，并支持按住横滑跟手切换。
 */
@Composable
private fun FloatingCapsuleNavigationBar(
    items: List<AdaptiveNavItem>,
    selectedRoute: String?,
    onSelect: (String) -> Unit,
    haptic: (PixivHaptics.HapticCue) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (items.isEmpty()) return
    val colorScheme = MaterialTheme.colorScheme
    val colorStyle = LocalColorStyleEnabled.current
    val selectedIndex = items.indexOfFirst { it.route == selectedRoute }
    val spatialSpec = MaterialTheme.motionScheme.defaultSpatialSpec<Float>()
    val dragScaleSpec = MaterialTheme.motionScheme.fastSpatialSpec<Float>()
    val density = LocalDensity.current

    val (sliderState, highlightedIndex) = rememberNavBarSliderState(
        selectedIndex = selectedIndex,
        itemCount = items.size,
        spatialSpec = spatialSpec,
        haptic = haptic,
    )
    val dragScaleProgress = animateFloatAsState(
        targetValue = if (sliderState.isDragging) 1f else 0f,
        animationSpec = dragScaleSpec,
        label = "floatingNavDragScale",
    )
    val indicatorColors = rememberNavIndicatorColors(items, colorStyle)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(NavigationBarDefaults.windowInsets)
            .padding(horizontal = FloatingNavHorizontalMargin)
            .padding(bottom = FloatingNavBottomMargin),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = FloatingNavMaxWidth)
                .fillMaxWidth()
                .height(FloatingNavBarHeight),
            shape = AppShapes.pill,
            color = colorScheme.surfaceContainerHigh,
            shadowElevation = 6.dp,
            border = BorderStroke(0.5.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(FloatingNavInnerPadding),
            ) {
                val itemWidth = maxWidth / items.size
                val indicatorHeight = maxHeight
                val itemWidthPx = with(density) { itemWidth.toPx() }
                val scrubModifier = rememberNavBarScrubModifier(
                    sliderState = sliderState,
                    items = items,
                    selectedIndex = selectedIndex,
                    itemWidthPx = itemWidthPx,
                    spatialSpec = spatialSpec,
                    onSelect = onSelect,
                    haptic = haptic,
                )

                Box(modifier = Modifier.fillMaxSize().then(scrubModifier)) {
                    if (selectedIndex >= 0 || sliderState.isDragging) {
                        Box(
                            modifier = Modifier
                                .size(width = itemWidth, height = indicatorHeight)
                                .graphicsLayer {
                                    translationX = sliderState.position.value * itemWidthPx
                                    val scaleProgress = dragScaleProgress.value
                                    scaleX = 1f + 0.05f * scaleProgress
                                    scaleY = 1f + 0.03f * scaleProgress
                                }
                                .drawBehind {
                                    val color = interpolateNavIndicatorColor(
                                        position = sliderState.position.value,
                                        colors = indicatorColors,
                                    )
                                    val radius = size.height / 2f
                                    drawRoundRect(
                                        color = color,
                                        cornerRadius = CornerRadius(radius, radius),
                                    )
                                },
                        )
                    }

                    Row(modifier = Modifier.fillMaxSize()) {
                        items.forEachIndexed { index, item ->
                            val semanticSelected = item.route == selectedRoute
                            val visualSelected = index == highlightedIndex
                            val selectedTint = if (colorStyle) {
                                resolveAccent(
                                    if (item.accent == Color.Unspecified) colorScheme.primary else item.accent,
                                )
                            } else {
                                // 悬浮胶囊中标签位于 secondaryContainer 滑块内，单色模式用 onSecondaryContainer 保对比度
                                colorScheme.onSecondaryContainer
                            }
                            val tourModifier = item.tourTarget?.let { target ->
                                Modifier.appTourTarget(
                                    target = target,
                                    shape = RevealShape.RoundRect(24.dp),
                                    padding = PaddingValues(2.dp),
                                )
                            } ?: Modifier
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .then(tourModifier)
                                    .semantics(mergeDescendants = true) {
                                        selected = semanticSelected
                                        role = Role.Tab
                                        onClick {
                                            if (!semanticSelected) {
                                                haptic(PixivHaptics.HapticCue.SELECT)
                                            }
                                            onSelect(item.route)
                                            true
                                        }
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                NavBarIcon(
                                    selected = visualSelected,
                                    icon = item.icon,
                                    selectedIcon = item.selectedIcon,
                                    label = item.label,
                                    tint = if (visualSelected) selectedTint else colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = item.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (visualSelected) selectedTint else colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(top = Spacing.xxs),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

internal val FloatingNavBarHeight = 64.dp
internal val FloatingNavHorizontalMargin = 16.dp
internal val FloatingNavBottomMargin = 12.dp
internal val FloatingNavMaxWidth = 420.dp
internal val FloatingNavInnerPadding = 4.dp

@Composable
fun AdaptiveContentBox(
    modifier: Modifier = Modifier,
    maxWidth: Dp = MAX_CONTENT_WIDTH_DP.dp,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .widthIn(max = maxWidth),
        ) {
            content()
        }
    }
}

/** 限宽 [maxWidth] 约束 TopAppBar 标题区，避免宽屏下与下方 [AdaptiveContentBox] 错位。 */
@Composable
fun AdaptiveContentTitle(
    text: String,
    modifier: Modifier = Modifier,
    maxWidth: Dp = MAX_CONTENT_WIDTH_DP.dp,
) {
    Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.widthIn(max = maxWidth)) {
            Text(text, fontWeight = FontWeight.SemiBold)
        }
    }
}
