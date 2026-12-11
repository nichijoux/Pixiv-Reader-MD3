package com.pixiv.reader.core.ui.component.layout

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BottomBarPanelTest {
    @Test
    fun `滚动隐藏会关闭面板，恢复底栏时维持收起`() {
        val bar = BottomBarAutoHideController(hideThresholdPx = 40f, showThresholdPx = 24f)
        val panel = BottomBarPanelState()
        panel.toggle(bar.isVisible)
        assertTrue(panel.expanded)

        bar.onScrollDelta(consumedY = -40f, availableY = 0f)
        panel.updateAvailability(bar.isVisible)
        panel.toggle(bar.isVisible)
        assertFalse(panel.expanded)

        bar.onScrollDelta(consumedY = 24f, availableY = 0f)
        panel.updateAvailability(bar.isVisible)
        assertTrue(bar.isVisible)
        assertFalse(panel.expanded)
    }

    @Test
    fun `再次点击和显式关闭都收起面板`() {
        val panel = BottomBarPanelState()
        panel.toggle(available = true)
        panel.toggle(available = true)
        assertFalse(panel.expanded)
        panel.toggle(available = true)
        panel.dismiss()
        assertFalse(panel.expanded)
    }
}
