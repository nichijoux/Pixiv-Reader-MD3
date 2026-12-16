package com.pixiv.reader.core.ui.component.layout

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.detail.LocalHeroMorphEnabled
import com.pixiv.reader.core.ui.component.detail.LocalNavAnimatedVisibilityScope

private const val LIST_MAX_WIDTH_DP = 760
private const val PANE_GAP_DP = 24
private const val PANE_MIN_DP = 280
private const val PANE_MAX_DP = 460
private const val LIST_MIN_DP = 400
private const val PANE_WIDTH_FRACTION = 0.34f

internal fun detailPaneWidth(contentWidth: Float, minListWidth: Float = LIST_MIN_DP.toFloat()): Float? {
    val pane = (contentWidth * PANE_WIDTH_FRACTION).coerceIn(PANE_MIN_DP.toFloat(), PANE_MAX_DP.toFloat())
    val list = contentWidth - pane - PANE_GAP_DP
    return if (list >= minListWidth) pane else null
}

/** 宽度只决定能否并排；详情是否打开完全由调用方的选中项决定。 */
internal class ListDetailLayout(
    availableWidth: Dp,
    selected: Any?,
    minListWidth: Dp = LIST_MIN_DP.dp,
) {
    private val pane = detailPaneWidth(availableWidth.value, minListWidth.value)?.dp
    val paneEnabled = pane != null
    val showDetail = selected != null
    val showList = paneEnabled || !showDetail
    val listWidth = if (pane != null) {
        availableWidth - pane - PANE_GAP_DP.dp
    } else {
        minOf(LIST_MAX_WIDTH_DP.dp, availableWidth)
    }
    val detailWidth = pane ?: availableWidth
}

/** 与实际列表相同的限宽；[availableWidth] 应已扣除导航栏、用户列等占用。 */
fun detailListWidth(availableWidth: Dp, minListWidth: Dp = LIST_MIN_DP.dp): Dp =
    ListDetailLayout(availableWidth, selected = null, minListWidth = minListWidth).listWidth

/** 顶栏返回和系统返回共用子层级（评论 → 作品 → 列表），未选中时仍由页面导航。 */
@Composable
fun detailPaneBackAction(selected: Any?, onBack: () -> Unit): () -> Unit {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    return if (selected != null && dispatcher != null) dispatcher::onBackPressed else onBack
}

/**
 * [listContent] 收到的 paneEnabled 只用于决定新点击走右栏还是独立路由。
 * 收窄时已选详情沿用原组合并占满内容区；列表留在原组合内等待返回，展开时仍能并排。
 * 只有清空 [selected] 才关闭详情；[onBack] 为 null 时默认 [onClose]。
 */
@Composable
fun ListDetailOverlay(
    selected: Any?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    minListWidth: Dp = LIST_MIN_DP.dp,
    onBack: (() -> Unit)? = null,
    listContent: @Composable (listMaxWidth: Dp, paneEnabled: Boolean) -> Unit,
    detailPane: @Composable () -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val panes = ListDetailLayout(maxWidth, selected, minListWidth)
        // 仅开合改变平移动画进度，跨过双栏断点不重播入场。
        val progress by animateFloatAsState(
            targetValue = if (panes.showDetail) 1f else 0f,
            animationSpec = MaterialTheme.motionScheme.defaultSpatialSpec(),
            label = "listDetailProgress",
        )
        val slideSpec = MaterialTheme.motionScheme.defaultSpatialSpec<IntOffset>()
        val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
        val listShift = if (panes.paneEnabled) (maxWidth - panes.listWidth) / 2 else 0.dp
        val focusManager = LocalFocusManager.current
        var listHasFocus by remember { mutableStateOf(false) }
        LaunchedEffect(panes.showList, listHasFocus) {
            if (!panes.showList && listHasFocus) focusManager.clearFocus(force = true)
        }

        // 详情由此处承载时不和独立导航页争用 hero sharedBounds。
        val heroMorphEnabled = LocalHeroMorphEnabled.current && !panes.paneEnabled && !panes.showDetail
        CompositionLocalProvider(LocalHeroMorphEnabled provides heroMorphEnabled) {
            Box(modifier = Modifier.fillMaxSize()) {
                // 不销毁列表，也不让窄窗下不可见的卡片参与测量、点击、键盘或无障碍遍历。
                Layout(
                    modifier = Modifier.fillMaxSize().then(
                        if (panes.showList) Modifier else Modifier.clearAndSetSemantics {},
                    ),
                    content = {
                        Box(
                            Modifier.fillMaxSize()
                                .onFocusChanged { listHasFocus = it.hasFocus }
                                .focusGroup(),
                        ) {
                            listContent(panes.listWidth, panes.paneEnabled)
                        }
                    },
                ) { measurables, constraints ->
                    val list = if (panes.showList) measurables.single().measure(constraints) else null
                    val shiftPx = -direction * listShift.toPx()
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        list?.placeWithLayer(0, 0) { translationX = shiftPx * progress }
                    }
                }

                // 比列表后注册，比详情内的评论等先注册：始终由最深的可见层处理返回。
                BackHandler(enabled = panes.showDetail) { (onBack ?: onClose)() }
                AnimatedVisibility(
                    visible = panes.showDetail,
                    enter = if (panes.paneEnabled) {
                        slideInHorizontally(slideSpec) { direction * it }
                    } else EnterTransition.None,
                    exit = if (panes.paneEnabled) {
                        slideOutHorizontally(slideSpec) { direction * it }
                    } else ExitTransition.None,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(panes.detailWidth)
                        .padding(bottom = LocalNavBarBottomPadding.current),
                ) {
                    CompositionLocalProvider(LocalNavAnimatedVisibilityScope provides null) {
                        detailPane()
                    }
                }
            }
        }
    }
}
