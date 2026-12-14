package com.pixiv.reader.feature.viewer

import com.pixiv.reader.core.common.config.ViewerOrientation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerGestureHintsTest {

    @Test
    fun `单页普通图展示缩放快捷菜单与下拉关闭`() {
        val hints = buildViewerGestureHints(isGif = false, pageCount = 1, orientation = ViewerOrientation.HORIZONTAL)
        assertEquals(
            listOf(ViewerGestureHintKind.ZOOM_AND_QUICK_MENU, ViewerGestureHintKind.PULL_DISMISS),
            hints,
        )
    }

    @Test
    fun `多页无缝模式提示无缝画布且不提示下拉关闭或长按菜单`() {
        val hints = buildViewerGestureHints(isGif = false, pageCount = 5, orientation = ViewerOrientation.SEAMLESS)
        assertEquals(3, hints.size)
        assertTrue(ViewerGestureHintKind.SEAMLESS_CANVAS in hints)
        assertTrue(ViewerGestureHintKind.MULTIPAGE_SCRUBBER in hints)
        assertTrue(ViewerGestureHintKind.PAGING_OPTIONS in hints)
        assertFalse(ViewerGestureHintKind.PULL_DISMISS in hints)
        assertFalse(ViewerGestureHintKind.ZOOM_AND_QUICK_MENU in hints)
    }

    @Test
    fun `动图优先展示三格式导出提示`() {
        val hints = buildViewerGestureHints(isGif = true, pageCount = 1, orientation = ViewerOrientation.HORIZONTAL)
        assertEquals(
            listOf(ViewerGestureHintKind.UGOIRA_EXPORT, ViewerGestureHintKind.PULL_DISMISS),
            hints,
        )
    }
}
