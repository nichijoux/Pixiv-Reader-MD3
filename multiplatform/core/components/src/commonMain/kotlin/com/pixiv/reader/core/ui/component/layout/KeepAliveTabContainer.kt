package com.pixiv.reader.core.ui.component.layout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import com.pixiv.reader.core.ui.component.feedback.LocalSkeletonVisible

/** 保活已访问的标签。仅测量当前页和退场页，绘制时读取动画进度，隐藏页不接收点击。 */
@Composable
fun KeepAliveTabContainer(
    visitedTabs: List<String>,
    activeTab: String,
    tabOrder: Map<String, Int>,
    tabHost: @Composable (route: String, current: Boolean, content: @Composable () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    covered: Boolean = false,
    tabContent: @Composable (route: String) -> Unit,
) {
    val motionScheme = MaterialTheme.motionScheme
    var lastActiveTab by remember { mutableStateOf(activeTab) }
    var outgoingTab by remember { mutableStateOf<String?>(null) }
    var slideDirection by remember { mutableIntStateOf(1) }
    // 代数锁：切 Tab 当帧同步推进 transitionGeneration，确保首帧绘制直接读 p=0f，
    // 消除「第 1 帧新页满不透明闪现 → 第 2 帧 LaunchedEffect 拉回 0 再滑入」的抖动。
    var transitionGeneration by remember { mutableIntStateOf(0) }
    var animatingGeneration by remember { mutableIntStateOf(0) }
    val progress = remember { Animatable(1f) }

    if (activeTab != lastActiveTab) {
        val from = lastActiveTab
        val fromIdx = tabOrder[from] ?: 0
        val toIdx = tabOrder[activeTab] ?: 0
        slideDirection = if (toIdx >= fromIdx) 1 else -1
        outgoingTab = from
        lastActiveTab = activeTab
        transitionGeneration++
    }

    LaunchedEffect(transitionGeneration) {
        if (transitionGeneration == 0) return@LaunchedEffect
        progress.snapTo(0f)
        animatingGeneration = transitionGeneration
        progress.animateTo(
            targetValue = 1f,
            animationSpec = motionScheme.defaultEffectsSpec(),
        )
        outgoingTab = null
    }

    Layout(
        modifier = modifier,
        content = {
            visitedTabs.forEach { route ->
                key(route) {
                    val isCurrent = route == activeTab
                    tabHost(route, isCurrent) {
                        Box(
                            modifier = Modifier
                                .layoutId(route)
                                .fillMaxSize()
                                .graphicsLayer {
                                    val outgoing = outgoingTab
                                    val p = if (animatingGeneration == transitionGeneration) {
                                        progress.value
                                    } else {
                                        0f
                                    }
                                    when {
                                        isCurrent && outgoing != null -> {
                                            translationX = size.width * 0.04f * slideDirection * (1f - p)
                                            alpha = p.coerceIn(0f, 1f)
                                        }

                                        outgoing == route -> {
                                            translationX = -size.width * 0.03f * slideDirection * p
                                            alpha = (1f - p).coerceIn(0f, 1f)
                                        }

                                        else -> {
                                            translationX = 0f
                                            alpha = 1f
                                        }
                                    }
                                },
                        ) {
                            val visible = !covered && (isCurrent || route == outgoingTab)
                            CompositionLocalProvider(LocalSkeletonVisible provides visible) {
                                tabContent(route)
                            }
                        }
                    }
                }
            }
        },
    ) { measurables, constraints ->
        val width = constraints.maxWidth
        val height = constraints.maxHeight
        val childConstraints = Constraints.fixed(width, height)
        val activePlaceable = measurables
            .firstOrNull { it.layoutId == activeTab }
            ?.measure(childConstraints)
        val outgoingRoute = outgoingTab?.takeIf { it != activeTab }
        val outgoingPlaceable = outgoingRoute?.let { out ->
            measurables.firstOrNull { it.layoutId == out }?.measure(childConstraints)
        }
        layout(width, height) {
            outgoingPlaceable?.placeRelative(0, 0, zIndex = 0f)
            activePlaceable?.placeRelative(0, 0, zIndex = 1f)
        }
    }
}

// 搜索浮层保留已访问的主标签。搜索栏转场启用时只淡入淡出，避免和搜索栏的移动叠加。
@Composable
fun DiscoverOverlay(
    visibility: MutableTransitionState<Boolean>,
    searchHeroEnabled: Boolean,
    content: @Composable AnimatedVisibilityScope.() -> Unit,
) {
    val motionScheme = MaterialTheme.motionScheme
    AnimatedVisibility(
        visibleState = visibility,
        enter = if (searchHeroEnabled) {
            fadeIn(motionScheme.defaultEffectsSpec())
        } else {
            slideInVertically(motionScheme.defaultEffectsSpec<IntOffset>()) { it / 24 } +
                fadeIn(motionScheme.defaultEffectsSpec())
        },
        exit = if (searchHeroEnabled) {
            fadeOut(motionScheme.fastEffectsSpec())
        } else {
            slideOutVertically(motionScheme.fastEffectsSpec<IntOffset>()) { it / 24 } +
                fadeOut(motionScheme.fastEffectsSpec())
        },
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxSize()
                // 拦截空白处点击避免穿透到下方常驻主 Tab
                .pointerInput(Unit) {},
        ) {
            content(this@AnimatedVisibility)
        }
    }
}
