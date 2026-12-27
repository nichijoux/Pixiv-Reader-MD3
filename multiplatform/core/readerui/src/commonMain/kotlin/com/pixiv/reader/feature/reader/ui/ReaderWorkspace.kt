package com.pixiv.reader.feature.reader.ui

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pixiv.reader.core.common.config.ReaderDualPageMode
import com.pixiv.reader.core.common.config.ReaderPageMode
import com.pixiv.reader.core.common.ui.MAX_CONTENT_WIDTH_DP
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

data class ReaderLayout(val columns: Int) {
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
    return ReaderLayout(if (dual) 2 else 1)
}

/** 每侧 padding 各自取整，奇数像素的跨页以较窄的一栏为准，避免边界字被挤到下一行。 */
fun Density.readerTextWidth(paperWidthPx: Int, columns: Int): Dp =
    (paperWidthPx / columns - PAGE_H_PADDING.roundToPx() * 2).coerceAtLeast(1).toDp()

@Composable
fun ReaderWorkspace(
    prefs: ReaderPrefsState,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(layout: ReaderLayout) -> Unit,
) {
    BoxWithConstraints(
        modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        content(LocalDensity.current.readerLayout(maxWidth, maxHeight, prefs))
    }
}
