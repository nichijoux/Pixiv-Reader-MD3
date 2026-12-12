package com.pixiv.reader.core.ui.component.layout

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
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
    panelAction: BottomBarPanelAction? = null,
    content: @Composable (PaddingValues) -> Unit,
) {
    val size = currentWindowSizeClass()
    val useRail = size.useRail()
    val haptic = rememberHapticCue()
    val autoHideController = rememberBottomBarAutoHideController()
    val barVisible = keepBottomBarVisible || autoHideController.isVisible
    val panelAvailable = panelAction?.enabled == true && showBottomBar && !useRail &&
        navBarStyle == BottomNavBarStyle.FLOATING_CAPSULE && barVisible
    val panelState = rememberBottomBarPanelState(selectedRoute, panelAvailable)
    val floatingHeightPx = bottomBarHeightPx(FloatingNavBarHeight + FloatingNavBottomMargin)

    LaunchedEffect(selectedRoute, showBottomBar, navBarStyle, keepBottomBarVisible) {
        autoHideController.show()
    }

    var barHeightPx by remember { mutableIntStateOf(0) }
    val hiddenFraction by animateFloatAsState(
        targetValue = if (barVisible) 0f else 1f,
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
                            Icon(
                                Icons.Filled.Menu,
                                contentDescription = androidx.compose.ui.res.stringResource(
                                    com.pixiv.reader.core.ui.R.string.nav_toggle_rail_cd,
                                ),
                            )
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
            BackHandler(enabled = panelAvailable && panelState.expanded) { panelState.dismiss() }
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
                    val barModifier = Modifier.graphicsLayer {
                        // 贴边栏限制下限 0，避免回弹时底缘短暂悬空露缝。
                        translationY = if (style == BottomNavBarStyle.DOCKED) {
                            (barHeightPx * hiddenFraction).coerceAtLeast(0f)
                        } else {
                            floatingHeightPx * hiddenFraction
                        }
                        alpha = (1f - hiddenFraction).coerceIn(0f, 1f)
                    }
                    when (style) {
                        BottomNavBarStyle.DOCKED -> SlidingIndicatorNavigationBar(
                            items = items,
                            selectedRoute = selectedRoute,
                            onSelect = onSelect,
                            haptic = haptic,
                            modifier = barModifier.onSizeChanged { barHeightPx = it.height },
                        )
                        BottomNavBarStyle.FLOATING_CAPSULE -> if (items.isNotEmpty()) {
                            FloatingBottomBar(
                                action = panelAction,
                                panelState = panelState,
                                enabled = panelAvailable,
                                modifier = barModifier,
                                navInsetModifier = Modifier.windowInsetsPadding(NavigationBarDefaults.windowInsets),
                            ) {
                                NavBarSliderTrack(
                                    items = items,
                                    selectedRoute = selectedRoute,
                                    onSelect = { route ->
                                        panelState.dismiss()
                                        onSelect(route)
                                    },
                                    haptic = haptic,
                                    floating = true,
                                    modifier = Modifier.fillMaxSize().padding(FloatingNavInnerPadding),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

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
