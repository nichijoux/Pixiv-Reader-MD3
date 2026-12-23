package com.pixiv.reader.feature.reader.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import com.pixiv.reader.feature.reader.state.ReaderTapZone
import com.pixiv.reader.feature.reader.state.readerTapZone

/**
 * 快速轻点检测：无移动且在长按阈值内抬起才回调。
 * 不消费 down/move 且 requireUnconsumed=false：下层 Pager/LazyColumn/卷页消费的移动仍可见，
 * 翻页/滚动手势的松手 up 才不会被误判为轻点（「滑动误触工具栏」的根因）。
 */
private fun Modifier.quickTap(onTap: (Offset, Size) -> Unit): Modifier = composed {
    val currentTap by rememberUpdatedState(onTap)
    pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            var tapPosition = Offset.Zero
            var tapped = false
            while (true) {
                // awaitPointerEvent 默认 Main pass：下层 Pager/LazyColumn/卷页 消费的移动事件仍可见，
                // 翻页/滚动手势的松手 up 不会因消费被跳过 → 配合下方移动判定取消误判点击
                val event = awaitPointerEvent()
                if (event.changes.size > 1) break
                val change = event.changes.firstOrNull { it.id == down.id } ?: continue
                if (change.changedToUpIgnoreConsumed()) {
                    // 抬起：按住时长 < 长按阈值 且 无移动 → 快速点击
                    if (change.uptimeMillis - down.uptimeMillis <
                        viewConfiguration.longPressTimeoutMillis
                    ) {
                        tapPosition = down.position
                        tapped = true
                    }
                    break
                }
                // 移动超 slop = 拖动（含长按后拖动）→ 取消点击，事件留给下层滚动
                if (change.positionChanged() &&
                    (change.position - down.position).getDistance() >
                    viewConfiguration.touchSlop
                ) {
                    break
                }
            }
            if (tapped) {
                currentTap(tapPosition, Size(size.width.toFloat(), size.height.toFloat()))
            }
        }
    }
}

/**
 * 触控井字九宫格（quickTap 之上，分区判定与仿真模式共用 [readerTapZone]）：中间格切换工具栏；
 * 其余 8 格同样沿中间对称轴平分为左右两半——工具栏显示时点击关闭（避免误翻页），隐藏时
 * 左半区翻上一页、右半区翻下一页（滑动模式无翻页，仅关闭工具栏）。
 */
internal fun Modifier.tapZones(
    isBarsVisible: () -> Boolean,
    onToggleBars: () -> Unit,
    onCloseBars: () -> Unit,
    onPrevPage: () -> Unit,
    onNextPage: () -> Unit,
): Modifier = quickTap { offset, containerSize ->
    // 中间格切换工具栏；左右半区翻页/关闭
    when (readerTapZone(offset.x, offset.y, containerSize.width, containerSize.height)) {
        ReaderTapZone.CENTER -> onToggleBars()
        ReaderTapZone.LEFT -> if (isBarsVisible()) onCloseBars() else onPrevPage()
        ReaderTapZone.RIGHT -> if (isBarsVisible()) onCloseBars() else onNextPage()
    }
}
