package com.pixiv.reader.core.ui.component.layout

import com.pixiv.reader.shared.design.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.ui.useRail
import com.pixiv.reader.core.ui.component.detail.heroReturnChrome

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
 * Medium+ 走左侧 [TabletNavigationRail]；[content] 固定接收 `PaddingValues(0.dp)`。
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
                    TabletNavigationRail(items, selectedRoute, onSelect)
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
                    AdaptiveBottomBar(
                        items = items,
                        selectedRoute = selectedRoute,
                        onSelect = onSelect,
                        style = style,
                        modifier = barModifier,
                        applyWindowInsets = true,
                        panelAction = panelAction,
                        panelState = panelState,
                        panelEnabled = panelAvailable,
                        onDockedHeightChanged = { barHeightPx = it },
                    )
                }
            }
        }
    }
}
