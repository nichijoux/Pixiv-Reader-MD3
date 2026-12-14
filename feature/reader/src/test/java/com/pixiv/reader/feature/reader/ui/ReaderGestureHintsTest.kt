package com.pixiv.reader.feature.reader.ui

import com.pixiv.reader.core.common.config.ReaderPageMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderGestureHintsTest {

    @Test
    fun `滑动模式仅提示工具栏与双指字号且不提示左边缘亮度`() {
        val hints = buildReaderGestureHints(ReaderPageMode.SCROLL, volumeKeyPaging = true)
        assertEquals(
            listOf(ReaderGestureHintKind.CENTER_TOOLBAR, ReaderGestureHintKind.PINCH_FONT_SIZE),
            hints,
        )
        assertFalse(ReaderGestureHintKind.LEFT_EDGE_BRIGHTNESS in hints)
        assertFalse(ReaderGestureHintKind.VOLUME_KEY_PAGING in hints)
    }

    @Test
    fun `翻页与仿真模式根据音量键开关展示对应手势`() {
        val paginateDefault = buildReaderGestureHints(ReaderPageMode.PAGINATE, volumeKeyPaging = false)
        assertTrue(ReaderGestureHintKind.LEFT_EDGE_BRIGHTNESS in paginateDefault)
        assertFalse(ReaderGestureHintKind.VOLUME_KEY_PAGING in paginateDefault)

        val simulationVolume = buildReaderGestureHints(ReaderPageMode.SIMULATION, volumeKeyPaging = true)
        assertTrue(ReaderGestureHintKind.VOLUME_KEY_PAGING in simulationVolume)
        assertEquals(3, simulationVolume.size)
    }
}
