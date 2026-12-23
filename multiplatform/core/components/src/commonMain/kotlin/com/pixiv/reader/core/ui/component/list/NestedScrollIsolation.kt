package com.pixiv.reader.core.ui.component.list

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity

/**
 * 隔离内层纵向列表触顶/触底后残余的纵向滚动与惯性，避免漏传给外层纵向滚动容器或
 * ModalBottomSheet 触发同轴嵌套回弹抖动；当 [canScroll] 为 false（内容未溢出）时放行手势给外层。
 */
fun isolateVerticalNestedScroll(
    canScroll: () -> Boolean = { true },
): NestedScrollConnection = object : NestedScrollConnection {
    override fun onPostScroll(
        consumed: Offset,
        available: Offset,
        source: NestedScrollSource,
    ): Offset = if (canScroll()) available.copy(x = 0f) else Offset.Zero

    override suspend fun onPostFling(
        consumed: Velocity,
        available: Velocity,
    ): Velocity = if (canScroll()) available.copy(x = 0f) else Velocity.Zero
}

@Composable
fun Modifier.isolateVerticalNestedScroll(listState: LazyListState): Modifier {
    val connection = remember(listState) {
        isolateVerticalNestedScroll {
            listState.canScrollForward || listState.canScrollBackward
        }
    }
    return this.nestedScroll(connection)
}
