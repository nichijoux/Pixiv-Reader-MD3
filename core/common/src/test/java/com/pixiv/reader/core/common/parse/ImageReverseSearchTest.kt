package com.pixiv.reader.core.common.parse

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageReverseSearchTest {

    @Test
    fun `saucenao encodes target image url`() {
        val url = ImageReverseSearch.saucenaoUrl("https://i.pximg.net/img-master/img/123_p0.jpg")
        assertTrue(url.startsWith("https://saucenao.com/search.php?url="))
        assertTrue(url.contains("https%3A%2F%2Fi.pximg.net%2Fimg-master%2Fimg%2F123_p0.jpg"))
    }

    @Test
    fun `ascii2d encodes target image url`() {
        val url = ImageReverseSearch.ascii2dUrl("https://i.pximg.net/img-master/img/123_p0.jpg")
        assertTrue(url.startsWith("https://ascii2d.net/search/url/"))
        assertTrue(url.contains("https%3A%2F%2Fi.pximg.net%2Fimg-master%2Fimg%2F123_p0.jpg"))
    }

    @Test
    fun `blank url falls back to engine homepage`() {
        assertEquals(ImageReverseSearch.SAUCENAO_HOME, ImageReverseSearch.saucenaoUrl("  "))
        assertEquals(ImageReverseSearch.ASCII2D_HOME, ImageReverseSearch.ascii2dUrl(""))
    }
}
