package com.pixiv.reader.core.data

import com.pixiv.api.model.WebIllustPage
import com.pixiv.reader.core.network.model.IllustPageInfo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class PageSizesTest {
    private val page = IllustPageInfo("preview", "original", 10, 20)
    private val pages = listOf(page, page.copy(originalUrl = "second"))

    @Test
    fun viewerRejectsPartialSizesButDetailCanFillKnownPages() {
        val sizes = listOf(WebIllustPage(40, 60))
        assertSame(pages, pages.withPageSizes(sizes, requireSameCount = true))
        val result = pages.withPageSizes(sizes, requireSameCount = false)
        assertEquals(page.copy(width = 40, height = 60), result.first())
        assertSame(pages.last(), result.last())
    }

    @Test
    fun missingDimensionsKeepDecodedSize() {
        val sizes = listOf(WebIllustPage(0, 40), WebIllustPage(20, 30))
        val result = pages.withPageSizes(sizes, requireSameCount = true)
        assertSame(page, result.first())
        assertEquals(pages.last().copy(width = 20, height = 30), result.last())
    }
}
