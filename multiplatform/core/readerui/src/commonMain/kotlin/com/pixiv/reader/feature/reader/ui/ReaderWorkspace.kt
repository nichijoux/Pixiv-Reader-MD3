package com.pixiv.reader.feature.reader.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixiv.reader.core.common.config.ReaderDualPageMode
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.reader.state.ReaderPrefsState

/**
 * 锚点始终是原文偏移。单/双页和滚动共用这条规则：重排只读锚点，只有用户指定的跳转才写回。
 * 不使用页首代替原锚点，否则反复调整窗口会逐次向前漂移，甚至误报章节已读完。
 */
class ReaderAnchor(var offset: Int) {
    fun placed(jumpToChar: Int?, onJump: (Int) -> Unit) {
        if (jumpToChar == null) return
        offset = jumpToChar
        onJump(jumpToChar)
    }
}

data class ReaderLayout(val columns: Int, val sideTocWidth: Dp) {
    val maxPaperWidth get() = (MAX_CONTENT_WIDTH_DP * columns).dp
}

/** 输入是当前窗口扣除横向系统栏和挖孔后的净尺寸，不能使用设备的物理屏幕宽度。 */
internal fun Density.readerLayout(
    width: Dp,
    height: Dp,
    prefs: ReaderPrefsState,
): ReaderLayout {
    // 与正文使用同一 sp 转换，包含系统非线性字体缩放、应用字号覆盖和正字距。
    val advance = prefs.fontSize.sp.toDp() + (prefs.fontSize * prefs.letterSpacing.coerceAtLeast(0f)).sp.toDp()
    val margins = PAGE_H_PADDING * 2
    val landscape = width > height
    val requested = when (prefs.dualPageMode) {
        ReaderDualPageMode.OFF -> false
        ReaderDualPageMode.ALWAYS -> true
        ReaderDualPageMode.LANDSCAPE -> landscape
        ReaderDualPageMode.LANDSCAPE_OR_TABLET -> landscape || width >= 600.dp
    }
    // 自动模式每栏至少 18 个全角字。显式开启允许略紧的排版，但极窄分屏仍退回单页。
    val minLine = if (prefs.dualPageMode == ReaderDualPageMode.ALWAYS) {
        maxOf(248.dp, advance * 16)
    } else {
        maxOf(280.dp, advance * 18)
    }
    val dual = prefs.pageMode != ReaderPageMode.SCROLL && requested &&
        minOf(width / 2, MAX_CONTENT_WIDTH_DP.dp) - margins >= minLine
    val sideTocWidth = if (width >= 840.dp && height >= 480.dp) (width * 0.31f).coerceIn(284.dp, 352.dp) else 0.dp
    return ReaderLayout(if (dual) 2 else 1, sideTocWidth)
}

/** 每侧 padding 各自取整，奇数像素的跨页以较窄的一栏为准，避免边界字被挤到下一行。 */
fun Density.readerTextWidth(paperWidthPx: Int, columns: Int): Dp =
    (paperWidthPx / columns - PAGE_H_PADDING.roundToPx() * 2).coerceAtLeast(1).toDp()

@Composable
fun ReaderWorkspace(
    prefs: ReaderPrefsState,
    tocOpen: Boolean,
    onDismissToc: () -> Unit,
    toc: @Composable (enabled: Boolean) -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(layout: ReaderLayout, sideTocVisible: Boolean) -> Unit,
) {
    BoxWithConstraints(
        modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        val layout = LocalDensity.current.readerLayout(maxWidth, maxHeight, prefs)
        val sideTocVisible = tocOpen && layout.sideTocWidth > 0.dp
        // 目录只覆盖纸面，开合时正文始终使用相同的约束和分页结果。
        Box(Modifier.fillMaxSize()) { content(layout, sideTocVisible) }
        if (layout.sideTocWidth > 0.dp) {
            val motion = MaterialTheme.motionScheme
            val dismiss by rememberUpdatedState(onDismissToc)
            AnimatedVisibility(
                visible = sideTocVisible,
                modifier = Modifier.matchParentSize(),
                enter = fadeIn(motion.fastEffectsSpec()),
                exit = fadeOut(motion.fastEffectsSpec()),
            ) {
                Box(Modifier.fillMaxSize()) {
                    Box(
                        Modifier.matchParentSize().background(Color.Black.copy(alpha = 0.24f))
                            .pointerInput(Unit) { detectTapGestures { dismiss() } },
                    )
                    Box(
                        Modifier.width(layout.sideTocWidth).fillMaxHeight()
                            .animateEnterExit(
                                enter = slideInHorizontally(motion.defaultSpatialSpec()) { -it },
                                exit = slideOutHorizontally(motion.fastEffectsSpec()) { -it },
                            )
                            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
                            .padding(start = Spacing.md, top = Spacing.md, bottom = Spacing.md),
                    ) { toc(sideTocVisible) }
                }
            }
        }
    }
}
