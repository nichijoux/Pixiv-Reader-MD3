package com.pixiv.reader.core.ui.component.layout

import com.pixiv.reader.core.ui.theme.Spacing
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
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
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.appTourTarget
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.svenjacobs.reveal.RevealShape
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.LocalColorStyleEnabled
import com.pixiv.reader.core.ui.theme.resolveAccent
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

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

internal fun navBarPointerToIndex(positionPx: Float, itemSizePx: Float): Float =
    if (itemSizePx <= 0f) 0f else (positionPx / itemSizePx) - 0.5f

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
    vertical: Boolean,
    scrubEnabled: Boolean,
    spatialSpec: AnimationSpec<Float>,
    onSelect: (String) -> Unit,
    haptic: (PixivHaptics.HapticCue) -> Unit,
): Modifier {
    val scope = rememberCoroutineScope()
    val currentItems by rememberUpdatedState(items)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val canScrub by rememberUpdatedState(scrubEnabled)
    val currentSpatialSpec by rememberUpdatedState(spatialSpec)
    val currentOnSelect by rememberUpdatedState(onSelect)
    val currentHaptic by rememberUpdatedState(haptic)

    // 点按与拖拽由同一手势处理，避免拖动结束时子项收到抬起事件而误触发回顶。
    return Modifier.pointerInput(sliderState, vertical) {
        fun Offset.mainAxis() = if (vertical) y else x
        fun Offset.crossAxis() = if (vertical) x else y
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (down.type == PointerType.Mouse && !currentEvent.buttons.isPrimaryPressed) return@awaitEachGesture
            val navItems = currentItems
            val count = navItems.size
            if (count == 0) return@awaitEachGesture
            val itemSizePx = (if (vertical) size.height else size.width).toFloat() / count
            if (itemSizePx <= 0f) return@awaitEachGesture

            val touchSlop = viewConfiguration.touchSlop
            val velocityTracker = VelocityTracker()
            velocityTracker.addPointerInputChange(down)

            var dragged = false
            var cancelled = false
            var travel = Offset.Zero
            var grabOffset = 0f
            var latestPos = sliderState.position.value
            var lastUpPos = down.position

            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id }
                if (change == null || change.isConsumed || currentItems.size != count) {
                    cancelled = true
                    break
                }
                if (!change.pressed) {
                    lastUpPos = change.position
                    if (dragged) change.consume()
                    break
                }
                travel += change.positionChange()
                velocityTracker.addPointerInputChange(change)

                if (!dragged) {
                    val main = abs(travel.mainAxis())
                    val cross = abs(travel.crossAxis())
                    if (count > 1 && canScrub && main > touchSlop && main > cross) {
                        dragged = true
                        val downIndex = navBarPointerToIndex(down.position.mainAxis(), itemSizePx)
                        val currentPos = sliderState.position.value
                        // 落在滑块附近保留锚点实现零跳变抓拖，落在其他项直接跟指滑动
                        grabOffset = if (abs(downIndex - currentPos) <= NAV_BAR_GRAB_RADIUS) {
                            currentPos - downIndex
                        } else {
                            0f
                        }
                        sliderState.lastHapticIndex = currentSelectedIndex.coerceIn(0, count - 1)
                        sliderState.isDragging = true
                    } else if (cross > touchSlop || main > touchSlop) {
                        cancelled = true
                        break
                    }
                }
                if (dragged) {
                    change.consume()
                    latestPos = applyNavBarRubberBand(
                        rawIndex = navBarPointerToIndex(change.position.mainAxis(), itemSizePx) + grabOffset,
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
                    val velocity = velocityTracker.calculateVelocity()
                    val rawVelocity = (if (vertical) velocity.y else velocity.x) / itemSizePx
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
                    val tappedIndex = (lastUpPos.mainAxis() / itemSizePx).toInt().coerceIn(0, count - 1)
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

/**
 * 手机端底部导航栏本体（贴边栏 / 悬浮胶囊统一入口），供 [AdaptiveNavScaffold] 与外观风格向导共用。
 * [applyWindowInsets] 为 false 时不附加系统导航栏安全区内边距（用于预览容器）。
 */
@Composable
fun AdaptiveBottomBar(
    items: List<AdaptiveNavItem>,
    selectedRoute: String?,
    onSelect: (String) -> Unit,
    style: BottomNavBarStyle,
    modifier: Modifier = Modifier,
    applyWindowInsets: Boolean = true,
    panelAction: BottomBarPanelAction? = null,
    panelState: BottomBarPanelState? = null,
    panelEnabled: Boolean = false,
    onDockedHeightChanged: ((Int) -> Unit)? = null,
) {
    if (items.isEmpty()) return
    val haptic = rememberHapticCue()
    val effectivePanelState = panelState ?: rememberBottomBarPanelState(selectedRoute, panelEnabled)
    val navInsetModifier = if (applyWindowInsets) {
        Modifier.windowInsetsPadding(NavigationBarDefaults.windowInsets)
    } else {
        Modifier
    }
    when (style) {
        BottomNavBarStyle.DOCKED -> SlidingIndicatorNavigationBar(
            items = items,
            selectedRoute = selectedRoute,
            onSelect = onSelect,
            haptic = haptic,
            applyWindowInsets = applyWindowInsets,
            modifier = modifier.then(
                if (onDockedHeightChanged != null) {
                    Modifier.onSizeChanged { onDockedHeightChanged(it.height) }
                } else {
                    Modifier
                },
            ),
        )
        BottomNavBarStyle.FLOATING_CAPSULE -> FloatingBottomBar(
            action = panelAction,
            panelState = effectivePanelState,
            enabled = panelEnabled,
            modifier = modifier,
            navInsetModifier = navInsetModifier,
        ) {
            NavBarSliderTrack(
                items = items,
                selectedRoute = selectedRoute,
                onSelect = { route ->
                    effectivePanelState.dismiss()
                    onSelect(route)
                },
                haptic = haptic,
                floating = true,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(FloatingNavInnerPadding),
            )
        }
    }
}

/** 自绘贴边底栏：整栏唯一滑块支持点按跨项弹性位移与按住跟手横滑预览。 */
@Composable
internal fun SlidingIndicatorNavigationBar(
    items: List<AdaptiveNavItem>,
    selectedRoute: String?,
    onSelect: (String) -> Unit,
    haptic: (PixivHaptics.HapticCue) -> Unit,
    modifier: Modifier = Modifier,
    applyWindowInsets: Boolean = true,
) {
    if (items.isEmpty()) return
    val colorScheme = MaterialTheme.colorScheme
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
            NavBarSliderTrack(
                items = items,
                selectedRoute = selectedRoute,
                onSelect = onSelect,
                haptic = haptic,
                floating = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (applyWindowInsets) {
                            Modifier.windowInsetsPadding(NavigationBarDefaults.windowInsets)
                        } else {
                            Modifier
                        },
                    ),
            )
        }
    }
}

internal val NavBarHeight = 64.dp
private val NavIndicatorWidth = 56.dp
private val NavIndicatorHeight = 32.dp
private val NavIndicatorTopPadding = 6.dp

@Composable
internal fun NavBarSliderTrack(
    items: List<AdaptiveNavItem>,
    selectedRoute: String?,
    onSelect: (String) -> Unit,
    haptic: (PixivHaptics.HapticCue) -> Unit,
    floating: Boolean,
    modifier: Modifier = Modifier,
    vertical: Boolean = false,
    scrubEnabled: Boolean = true,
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
        label = if (floating) "floatingNavDragScale" else "dockedNavDragScale",
    )
    val indicatorColors = rememberNavIndicatorColors(items, colorStyle)

    BoxWithConstraints(modifier = modifier) {
        val itemWidth = if (vertical) maxWidth else maxWidth / items.size
        val itemHeight = if (vertical) maxHeight / items.size else maxHeight
        val itemSizePx = with(density) { (if (vertical) itemHeight else itemWidth).toPx() }
        val indicatorWidth = if (floating) itemWidth else NavIndicatorWidth
        val indicatorHeight = if (floating) itemHeight else NavIndicatorHeight
        val baseOffsetPx = if (floating) 0f else with(density) { ((itemWidth - indicatorWidth) / 2).toPx() }
        val dragScaleX = if (floating) 0.05f else 0.08f
        val dragScaleY = if (floating) 0.03f else 0.06f
        val scrubModifier = rememberNavBarScrubModifier(
            sliderState = sliderState,
            items = items,
            selectedIndex = selectedIndex,
            vertical = vertical,
            scrubEnabled = scrubEnabled,
            spatialSpec = spatialSpec,
            onSelect = onSelect,
            haptic = haptic,
        )

        Box(modifier = (if (floating) Modifier.fillMaxSize() else Modifier.fillMaxWidth()).then(scrubModifier)) {
            if (selectedIndex >= 0 || sliderState.isDragging) {
                Box(
                    modifier = Modifier
                        .then(if (floating) Modifier else Modifier.padding(top = NavIndicatorTopPadding))
                        .size(width = indicatorWidth, height = indicatorHeight)
                        .graphicsLayer {
                            val offset = sliderState.position.value * itemSizePx
                            translationX = if (vertical) 0f else baseOffsetPx + offset
                            translationY = if (vertical) offset else 0f
                            val scaleProgress = dragScaleProgress.value
                            scaleX = 1f + (if (vertical) dragScaleY else dragScaleX) * scaleProgress
                            scaleY = 1f + (if (vertical) dragScaleX else dragScaleY) * scaleProgress
                        }
                        .drawBehind {
                            val color = interpolateNavIndicatorColor(sliderState.position.value, indicatorColors)
                            val radius = size.minDimension / 2f
                            drawRoundRect(color = color, cornerRadius = CornerRadius(radius, radius))
                        },
                )
            }

            val tabs: @Composable (Modifier) -> Unit = { itemModifier ->
                items.forEachIndexed { index, item ->
                    val semanticSelected = item.route == selectedRoute
                    val visualSelected = index == highlightedIndex
                    val activate = {
                        if (!semanticSelected) haptic(PixivHaptics.HapticCue.SELECT)
                        onSelect(item.route)
                    }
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
                        // 悬浮胶囊中标签位于 secondaryContainer 滑块内，单色模式用 onSecondaryContainer 保对比度
                        selectedLabelTint = if (floating) colorScheme.onSecondaryContainer else colorScheme.onSurface
                    }
                    val tourModifier = item.tourTarget?.let { target ->
                        Modifier.appTourTarget(
                            target = target,
                            shape = RevealShape.RoundRect(if (floating) 24.dp else 16.dp),
                            padding = PaddingValues(2.dp),
                        )
                    } ?: Modifier
                    Column(
                        modifier = itemModifier
                            .then(tourModifier)
                            .then(if (vertical) railTabInput(activate) else Modifier)
                            .semantics(mergeDescendants = true) {
                                selected = semanticSelected
                                role = Role.Tab
                                onClick {
                                    activate()
                                    true
                                }
                            }
                            .then(if (floating) Modifier else Modifier.padding(top = NavIndicatorTopPadding)),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = if (floating) Arrangement.Center else Arrangement.Top,
                    ) {
                        val iconTint = if (visualSelected) selectedIconTint else colorScheme.onSurfaceVariant
                        if (floating) {
                            NavBarIcon(visualSelected, item.icon, item.selectedIcon, item.label, iconTint)
                        } else {
                            Box(modifier = Modifier.height(NavIndicatorHeight), contentAlignment = Alignment.Center) {
                                NavBarIcon(visualSelected, item.icon, item.selectedIcon, item.label, iconTint)
                            }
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
            if (vertical) {
                Column(Modifier.fillMaxSize()) {
                    tabs(Modifier.weight(1f).fillMaxWidth())
                }
            } else {
                Row(if (floating) Modifier.fillMaxSize() else Modifier.fillMaxWidth()) {
                    tabs(Modifier.weight(1f).then(if (floating) Modifier.fillMaxHeight() else Modifier.height(NavBarHeight)))
                }
            }
        }
    }
}

@Composable
private fun railTabInput(activate: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val focus = LocalFocusManager.current
    val scheme = MaterialTheme.colorScheme
    return Modifier
        .pointerHoverIcon(PointerIcon.Hand)
        .hoverable(source)
        .onKeyEvent { event ->
            when (event.key) {
                Key.DirectionUp, Key.DirectionDown -> {
                    if (event.type == KeyEventType.KeyDown) {
                        focus.moveFocus(if (event.key == Key.DirectionUp) FocusDirection.Up else FocusDirection.Down)
                    }
                    true
                }
                Key.Enter, Key.NumPadEnter, Key.Spacebar, Key.DirectionCenter -> {
                    if (event.type == KeyEventType.KeyUp) activate()
                    true
                }
                else -> false
            }
        }
        .focusable(interactionSource = source)
        .then(if (hovered) Modifier.background(scheme.onSurface.copy(alpha = 0.08f), AppShapes.pill) else Modifier)
        .then(if (focused) Modifier.border(2.dp, scheme.primary, AppShapes.pill) else Modifier)
}

internal val FloatingNavBarHeight = 64.dp
internal val FloatingNavHorizontalMargin = 16.dp
internal val FloatingNavBottomMargin = 12.dp
internal val FloatingNavMaxWidth = 420.dp
internal val FloatingNavInnerPadding = 4.dp
