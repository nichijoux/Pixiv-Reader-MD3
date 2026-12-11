package com.pixiv.reader.feature.reader

import com.pixiv.reader.feature.reader.state.ReaderPanel
import com.pixiv.reader.feature.reader.state.readerPanelAnchorPivotX
import com.pixiv.reader.feature.reader.state.stepReaderFontSize
import com.pixiv.reader.feature.reader.state.toggle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderPanelTest {
    @Test
    fun `重复点击收起，选择其他面板时替换当前面板`() {
        for (requested in ReaderPanel.entries) {
            assertEquals(requested, (null as ReaderPanel?).toggle(requested))
            assertNull(requested.toggle(requested))
            for (current in ReaderPanel.entries - requested) {
                assertEquals(requested, current.toggle(requested))
            }
        }
    }

    @Test
    fun `各面板锚点从左至右单调递增并处于合法区间`() {
        val ordered = listOf(
            ReaderPanel.TOC,
            ReaderPanel.SEARCH,
            ReaderPanel.APPEARANCE,
            ReaderPanel.PROGRESS,
        )
        for (floating in listOf(true, false)) {
            val pivots = ordered.map { readerPanelAnchorPivotX(it, floating) }
            pivots.forEach { p -> assertTrue(p in 0f..1f) }
            for (i in 1 until pivots.size) {
                assertTrue(pivots[i] > pivots[i - 1])
            }
        }
    }

    @Test
    fun `字号每次变动一格并钳位在阅读字号范围`() {
        assertEquals(16f, stepReaderFontSize(17f, -1))
        assertEquals(18f, stepReaderFontSize(17f, 1))
        assertEquals(14f, stepReaderFontSize(14f, -1))
        assertEquals(24f, stepReaderFontSize(24f, 1))
    }
}
