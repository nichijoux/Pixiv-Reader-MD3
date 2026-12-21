package com.pixiv.reader.feature.viewer

import com.pixiv.reader.core.network.model.IllustPageInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerPagesTest {
    @Test
    fun `整组无图进入重试态而缺少预览图时回退原图并保留页码`() {
        val missing = IllustPageInfo(" ", null)
        val original = IllustPageInfo(null, "original")
        assertTrue(listOf(missing).resolveViewerPages(emptyList()).isEmpty())
        val pages = listOf(missing, original).resolveViewerPages(emptyList())
        assertEquals(2, pages.size)
        assertEquals("original", pages[1].displayUrl)
        val measured = pages[1].copy(width = 640, height = 960)
        val reloaded = listOf(missing, original).resolveViewerPages(listOf(pages[0], measured))
        assertEquals(measured, reloaded[1])
    }
}
