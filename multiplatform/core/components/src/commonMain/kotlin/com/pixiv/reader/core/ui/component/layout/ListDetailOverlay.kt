package com.pixiv.reader.core.ui.component.layout

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import com.pixiv.reader.shared.design.BackHandler

/** 与实际列表相同的限宽；[availableWidth] 应已扣除导航栏、用户列等占用。 */
fun detailListWidth(availableWidth: Dp, minListWidth: Dp = LIST_MIN_DP.dp): Dp =
    ListDetailLayout(availableWidth, selected = null, minListWidth = minListWidth).listWidth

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

/** 手机由底栏提供净空，平板主列表和详情各自处理剩余系统栏。 */
@Composable
fun ListDetailScaffold(
    selected: Any?,
    onClose: () -> Unit,
    onBack: (() -> Unit)? = null,
    minListWidth: Dp = LIST_MIN_DP.dp,
    topBar: @Composable () -> Unit = {},
    snackbarHost: @Composable () -> Unit = {},
    leading: @Composable () -> Unit = {},
    listContent: @Composable (paneEnabled: Boolean) -> Unit,
    detailPane: @Composable () -> Unit,
) {
    Scaffold(
        topBar = topBar,
        snackbarHost = snackbarHost,
        modifier = Modifier.fillMaxSize(),
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding)) {
            leading()
            ListDetailOverlay(
                selected = selected,
                onClose = onClose,
                onBack = onBack,
                modifier = Modifier.weight(1f),
                minListWidth = minListWidth,
                listContent = { listMax, paneEnabled ->
                    AdaptiveContentBox(maxWidth = listMax) { listContent(paneEnabled) }
                },
                detailPane = detailPane,
            )
        }
    }
}
