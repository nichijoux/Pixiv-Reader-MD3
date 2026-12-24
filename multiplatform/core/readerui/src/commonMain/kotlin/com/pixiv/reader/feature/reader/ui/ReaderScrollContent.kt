package com.pixiv.reader.feature.reader.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.pixiv.reader.feature.reader.state.PageElement
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filterNotNull

data class ScrollItem(
    val key: Long,
    val element: PageElement,
    val anchorStart: Int,
    val anchorEnd: Int,
)

fun buildScrollItems(elements: List<PageElement>): List<ScrollItem> {
    var cursor = 0
    return elements.mapIndexed { index, element ->
        when (element) {
            is PageElement.TextLine -> {
                cursor = element.endChar
                ScrollItem(index.toLong(), element, element.startChar, element.endChar)
            }

            else -> ScrollItem(index.toLong(), element, cursor, cursor)
        }
    }
}

// 图片与段距会重复锚点，需查找第一个严格大于目标偏移的结束位置。
fun List<ScrollItem>.scrollIndexForChar(offset: Int): Int {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].anchorEnd <= offset) low = mid + 1 else high = mid
    }
    return low.coerceIn(0, lastIndex.coerceAtLeast(0))
}

@Composable
fun ScrollReaderContent(
    items: List<ScrollItem>,
    complete: Boolean,
    viewportHeight: Int,
    restoreCharOffset: Int,
    jumpToChar: Int?,
    onPosition: (offset: Int, atEnd: Boolean, scrolling: Boolean) -> Unit,
    onPageInfo: (Int, Int) -> Unit,
    onOpenImage: (String) -> Unit = {},
    onJumpHandled: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val currentOnPosition by rememberUpdatedState(onPosition)
    val currentOnJumpHandled by rememberUpdatedState(onJumpHandled)
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = items.scrollIndexForChar(restoreCharOffset))
    val anchor = remember { ReaderAnchor(restoreCharOffset) }
    val density = LocalDensity.current

    // 同一个协程先定位再订阅。换宽时旧列表的索引不能套用到新行表上，首个布局快照也不是滚动。
    LaunchedEffect(items, viewportHeight, jumpToChar, complete) {
        if (items.isEmpty()) return@LaunchedEffect
        listState.scrollToItem(items.scrollIndexForChar(jumpToChar ?: anchor.offset))
        anchor.placed(jumpToChar) {
            currentOnPosition(it, !listState.canScrollForward, false)
            currentOnJumpHandled()
        }
        snapshotFlow {
            val layout = listState.layoutInfo
            val index = listState.firstVisibleItemIndex
            val visible = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: return@snapshotFlow null
            val item = items.getOrNull(index) ?: return@snapshotFlow null
            val span = (item.anchorEnd - item.anchorStart).coerceAtLeast(0)
            val fraction = listState.firstVisibleItemScrollOffset.toFloat() / visible.size.coerceAtLeast(1)
            val offset = item.anchorStart + (span * fraction.coerceIn(0f, 1f)).toInt()
            val atEnd = complete && !listState.canScrollForward && layout.visibleItemsInfo.lastOrNull()?.index == items.lastIndex
            offset to atEnd
        }.filterNotNull().drop(1).collect { (offset, atEnd) ->
            anchor.offset = if (atEnd) items.last().anchorEnd else offset
            currentOnPosition(offset, atEnd, true)
        }
    }

    // 重排会重新绑定纸面并清空页码，即使章节的加载状态没变也要重新上报。
    LaunchedEffect(complete, items) { onPageInfo(0, 1) }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = PAGE_H_PADDING, vertical = PAGE_V_PADDING),
    ) {
        items(count = items.size, key = { items[it].key }) { index ->
            PageElementView(items[index].element, density, onOpenImage)
        }
    }
}
