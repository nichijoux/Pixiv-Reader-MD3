package com.pixiv.reader.feature.comic.state

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class ComicReaderProgressTest {
    @Test
    fun `视口中心落在长页末端时仍显示长页`() {
        assertEquals(1, comicPageAtViewportCenter(Layout(Item(1, -1500, 2050), Item(2, 550, 50)), 1, 6))
    }

    @Test
    fun `页顶定位到视口中心时命中目标页`() {
        assertEquals(2, comicPageAtViewportCenter(Layout(Item(1, 0, 500), Item(2, 500, 50)), 1, 6))
    }

    @Test
    fun `末尾续读区不会显示为额外一页`() {
        assertEquals(4, comicPageAtViewportCenter(Layout(Item(4, 0, 30), Item(5, 30, 970)), 4, 5))
    }

    @Test
    fun `空列表和初次布局都返回有效索引`() {
        assertEquals(0, comicPageAtViewportCenter(Layout(), 0, 0))
        assertEquals(2, comicPageAtViewportCenter(Layout(), 2, 4))
    }

    private class Item(
        override val index: Int,
        override val offset: Int,
        override val size: Int,
    ) : LazyListItemInfo {
        override val key: Any = index
        override val contentType: Any? = null
    }

    private class Layout(vararg items: LazyListItemInfo) : LazyListLayoutInfo {
        override val visibleItemsInfo = items.toList()
        override val viewportStartOffset = 0
        override val viewportEndOffset = 1000
        override val viewportSize = IntSize(400, 1000)
        override val totalItemsCount = visibleItemsInfo.size
        override val orientation = Orientation.Vertical
        override val reverseLayout = false
        override val beforeContentPadding = 0
        override val afterContentPadding = 0
        override val mainAxisItemSpacing = 0
    }
}
