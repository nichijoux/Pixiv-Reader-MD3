package com.pixiv.reader.core.ui.component.layout

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.BackHandler

/** 插画用顶栏避让状态栏。小说封面直达屏幕顶边，正文自行预留导航栏和浮动操作栏的空间。 */
@Composable
fun DetailPageScaffold(
    connection: NestedScrollConnection,
    modifier: Modifier = Modifier,
    topBar: (@Composable () -> Unit)? = null,
    snackbarHost: @Composable () -> Unit = {},
    content: @Composable BoxScope.(bottomPadding: Dp) -> Unit,
) {
    val immersive = topBar == null
    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = { topBar?.invoke() },
        snackbarHost = snackbarHost,
        containerColor = if (immersive) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.background,
        contentWindowInsets = if (immersive) WindowInsets(0, 0, 0, 0) else WindowInsets.statusBars,
    ) { padding ->
        val bottomInset = if (immersive) WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() else 0.dp
        val bottomBar = computeDetailActionBarBottomPadding(LocalBottomNavBarStyle.current)
        Box(Modifier.fillMaxSize().padding(padding).nestedScroll(connection)) {
            content(Spacing.lg + bottomBar + bottomInset)
        }
    }
}

/** 评论优先处理返回，再交给双栏容器关闭详情。 */
@Composable
fun DetailCommentsTransition(
    showComments: Boolean,
    onCloseComments: () -> Unit,
    comments: @Composable (() -> Unit) -> Unit,
    detail: @Composable () -> Unit,
) {
    BackHandler(enabled = showComments, onBack = onCloseComments)
    val motion = MaterialTheme.motionScheme
    AnimatedContent(
        targetState = showComments,
        transitionSpec = {
            fadeIn(motion.fastEffectsSpec()) togetherWith fadeOut(motion.fastEffectsSpec())
        },
        label = "detailComments",
    ) { visible ->
        if (visible) comments(onCloseComments) else detail()
    }
}
