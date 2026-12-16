package com.pixiv.reader.feature.reader.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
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
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.reader.state.ReaderPrefsState

/**
 * 锚点始终是原文偏移。单/双页和滚动共用这条规则：重排只读锚点，只有用户指定的跳转才写回。
 * 不使用页首代替原锚点，否则反复开关侧栏会逐次向前漂移，甚至误报章节已读完。
 */
internal class ReaderAnchor(var offset: Int) {
    fun placed(jumpToChar: Int?, onJump: (Int) -> Unit) {
        if (jumpToChar == null) return
        offset = jumpToChar
        onJump(jumpToChar)
    }
}

internal data class ReaderLayout(val columns: Int, val tocWidth: Dp) {
    val tocDocked get() = tocWidth > 0.dp
    val maxPaperWidth get() = (MAX_CONTENT_WIDTH_DP * columns).dp
}

/** 输入是当前窗口扣除横向系统栏和挖孔后的净尺寸，不能使用设备的物理屏幕宽度。 */
internal fun Density.readerLayout(
    width: Dp,
    height: Dp,
    prefs: ReaderPrefsState,
    tocOpen: Boolean,
): ReaderLayout {
    // 与正文使用同一 sp 转换，包含系统非线性字体缩放、应用字号覆盖和正字距。
    val advance = prefs.fontSize.sp.toDp() + (prefs.fontSize * prefs.letterSpacing.coerceAtLeast(0f)).sp.toDp()
    val margins = PAGE_H_PADDING * 2
    val sidebar = (width * 0.31f).coerceIn(284.dp, 352.dp)
    val canDock = width >= 840.dp && height >= 480.dp &&
        width - sidebar >= maxOf(420.dp, advance * 16 + margins)
    val tocWidth = if (tocOpen && canDock) sidebar else 0.dp
    val paper = width - tocWidth
    val landscape = paper > height
    val requested = when (prefs.dualPageMode) {
        ReaderDualPageMode.OFF -> false
        ReaderDualPageMode.ALWAYS -> true
        ReaderDualPageMode.LANDSCAPE -> landscape
        ReaderDualPageMode.LANDSCAPE_OR_TABLET -> landscape || paper >= 600.dp
    }
    // 自动模式每栏至少 18 个全角字。显式开启允许略紧的排版，但极窄分屏仍退回单页。
    val minLine = if (prefs.dualPageMode == ReaderDualPageMode.ALWAYS) {
        maxOf(248.dp, advance * 16)
    } else {
        maxOf(280.dp, advance * 18)
    }
    val dual = prefs.pageMode != ReaderPageMode.SCROLL && requested &&
        minOf(paper / 2, MAX_CONTENT_WIDTH_DP.dp) - margins >= minLine
    return ReaderLayout(if (dual) 2 else 1, tocWidth)
}

/** 每侧 padding 各自取整，奇数像素的跨页以较窄的一栏为准，避免边界字被挤到下一行。 */
internal fun Density.readerTextWidth(paperWidthPx: Int, columns: Int): Dp =
    (paperWidthPx / columns - PAGE_H_PADDING.roundToPx() * 2).coerceAtLeast(1).toDp()

@Composable
internal fun ReaderWorkspace(
    prefs: ReaderPrefsState,
    tocOpen: Boolean,
    toc: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(ReaderLayout) -> Unit,
) {
    BoxWithConstraints(
        modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)),
    ) {
        val layout = LocalDensity.current.readerLayout(maxWidth, maxHeight, prefs, tocOpen)
        Row(Modifier.fillMaxSize()) {
            if (layout.tocDocked) {
                Box(
                    Modifier.width(layout.tocWidth).fillMaxHeight()
                        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Vertical))
                        .padding(start = Spacing.md, top = Spacing.md, bottom = Spacing.md),
                ) { toc() }
            }
            // 正文、工具栏和翻译层共用稳定的组合位置；切换侧栏只改变约束，不重建翻页状态。
            Box(Modifier.weight(1f).fillMaxHeight()) { content(layout) }
        }
    }
}
