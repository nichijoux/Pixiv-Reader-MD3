package com.pixiv.reader.core.ui.component.detail

import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.pager.PagerState
import org.junit.Assert.assertEquals
import org.junit.Test

class IllustDetailPagingStateTest {
    @Test
    fun `跳页更新图片 Pager 并把详情滚回头图`() {
        val grid = LazyStaggeredGridState(3, 20)
        val state = IllustDetailPagingState(PagerState(0, 0f) { 6 }, grid)

        state.jumpToPage(4)

        assertEquals(4, state.currentPage)
        assertEquals(0, grid.firstVisibleItemIndex)
        assertEquals(0, grid.firstVisibleItemScrollOffset)
    }

    @Test
    fun `越界目标不改变图片页或详情滚动位置`() {
        val grid = LazyStaggeredGridState(3, 20)
        val state = IllustDetailPagingState(PagerState(1, 0f) { 3 }, grid)

        state.jumpToPage(-1)
        state.jumpToPage(3)

        assertEquals(1, state.currentPage)
        assertEquals(3, grid.firstVisibleItemIndex)
    }
}
