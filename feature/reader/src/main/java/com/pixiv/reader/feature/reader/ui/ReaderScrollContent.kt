package com.pixiv.reader.feature.reader.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import com.pixiv.reader.feature.reader.state.PageElement

internal data class ScrollItem(
    val key: Long,
    val element: PageElement,
    val anchorStart: Int,
    val anchorEnd: Int,
)

internal fun buildScrollItems(elements: List<PageElement>): List<ScrollItem> {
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
internal fun List<ScrollItem>.scrollIndexForChar(offset: Int): Int {
    var low = 0
    var high = size
    while (low < high) {
        val mid = (low + high) ushr 1
        if (this[mid].anchorEnd <= offset) low = mid + 1 else high = mid
    }
    return low.coerceIn(0, lastIndex.coerceAtLeast(0))
}

@Composable
internal fun ScrollReaderContent(
    elements: List<PageElement>,
    restoreCharOffset: Int,
    jumpToChar: Int?,
    onScrollOffset: (offset: Int, atEnd: Boolean) -> Unit,
    onPageInfo: (Int, Int) -> Unit,
    onOpenImage: (String) -> Unit = {},
    onJumpHandled: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val items = remember(elements) { buildScrollItems(elements) }
    val currentItems by rememberUpdatedState(items)
    val currentOnScrollOffset by rememberUpdatedState(onScrollOffset)
    val currentOnJumpHandled by rememberUpdatedState(onJumpHandled)
    val listState = rememberLazyListState()
    var restored by remember { mutableStateOf(false) }
    var anchorChar by remember { mutableIntStateOf(restoreCharOffset) }
    val density = LocalDensity.current

    LaunchedEffect(items, restoreCharOffset) {
        if (restored || items.isEmpty()) return@LaunchedEffect
        listState.scrollToItem(items.scrollIndexForChar(restoreCharOffset))
        anchorChar = restoreCharOffset
        restored = true
    }

    // 排版重排后按当前字符锚点恢复位置
    LaunchedEffect(items) {
        if (!restored || items.isEmpty()) return@LaunchedEffect
        val index = items.scrollIndexForChar(anchorChar)
        if (listState.firstVisibleItemIndex != index) {
            listState.scrollToItem(index)
        }
    }

    // 跳转后清空外部锚点，保证重复跳同一偏移仍生效
    LaunchedEffect(jumpToChar, items.isNotEmpty()) {
        val j = jumpToChar ?: return@LaunchedEffect
        if (items.isEmpty()) return@LaunchedEffect
        listState.scrollToItem(items.scrollIndexForChar(j))
        anchorChar = j
        currentOnJumpHandled()
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            if (!restored) return@snapshotFlow null
            val layout = listState.layoutInfo
            val index = listState.firstVisibleItemIndex
            val visible = layout.visibleItemsInfo.firstOrNull { it.index == index } ?: return@snapshotFlow null
            val item = currentItems.getOrNull(index) ?: return@snapshotFlow null
            val span = (item.anchorEnd - item.anchorStart).coerceAtLeast(0)
            val fraction = listState.firstVisibleItemScrollOffset.toFloat() / visible.size.coerceAtLeast(1)
            val offset = item.anchorStart + (span * fraction.coerceIn(0f, 1f)).toInt()
            val atEnd = !listState.canScrollForward && layout.visibleItemsInfo.lastOrNull()?.index == currentItems.lastIndex
            offset to atEnd
        }.collect { position ->
            val (offset, atEnd) = position ?: return@collect
            anchorChar = if (atEnd) currentItems.last().anchorEnd else offset
            currentOnScrollOffset(offset, atEnd)
        }
    }

    LaunchedEffect(Unit) { onPageInfo(0, 1) }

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
