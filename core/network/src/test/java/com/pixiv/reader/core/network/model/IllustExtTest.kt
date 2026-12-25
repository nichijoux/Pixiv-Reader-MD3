package com.pixiv.reader.core.network.model

import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.MetaPage
import com.pixiv.api.model.MetaSinglePage
import com.pixiv.reader.testing.DownloadSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class IllustExtTest {
    @Test fun emptyCandidatesKeepPageNumbersAndCannotTurnPreviewsIntoOriginals() {
        val art = Illust(15, page_count = 3, width = 1600, height = 900,
            meta_pages = DownloadSamples.mixedPages.map { (large, medium, original) ->
                MetaPage(image_urls = if (large == null) null else
                    ImageUrls(large = large, medium = medium, original = original))
            })
        val pages = art.toPages()
        assertEquals(DownloadSamples.expectedDisplay, pages.map { it.displayUrl.orEmpty() })
        assertEquals(DownloadSamples.expectedOriginal, pages.map { it.originalUrl.orEmpty() })
        assertEquals(listOf(1600, 0, 0), pages.map { it.width })
        assertEquals(listOf(900, 0, 0), pages.map { it.height })
    }

    @Test fun sharedPreviewAndOriginalKeepTheirPageAndSize() {
        val page = Illust(9, page_count = 1, width = 300, height = 480,
            image_urls = ImageUrls(large = DownloadSamples.preview),
            meta_single_page = MetaSinglePage(DownloadSamples.url)).toPages().single()
        assertEquals(DownloadSamples.preview, page.displayUrl)
        assertEquals(DownloadSamples.url, page.originalUrl)
        assertEquals(300 to 480, page.width to page.height)
    }

    @Test
    fun `single page uses image_urls and meta_single_page`() {
        val illust = Illust(
            id = 1L,
            page_count = 1,
            image_urls = ImageUrls(medium = "m", original = "o"),
            meta_single_page = MetaSinglePage(original_image_url = "orig"),
        )
        val pages = illust.toPages()
        assertEquals(1, pages.size)
        assertEquals("m", pages[0].displayUrl)
        assertEquals("orig", pages[0].originalUrl)
    }

    @Test
    fun `multi page maps meta_pages preserving original urls`() {
        val illust = Illust(
            id = 2L,
            page_count = 3,
            width = 1200,
            height = 1800,
            meta_pages = listOf(
                MetaPage(image_urls = ImageUrls(medium = "m0", original = "o0")),
                MetaPage(image_urls = ImageUrls(medium = "m1", original = "o1")),
                MetaPage(image_urls = ImageUrls(medium = "m2", original = "o2")),
            ),
        )
        val pages = illust.toPages()
        assertEquals(3, pages.size)
        assertEquals("m0", pages[0].displayUrl)
        assertEquals("o2", pages[2].originalUrl)
        assertEquals(1200, pages[0].width)
        assertEquals(1800, pages[0].height)
        assertEquals(0, pages[1].width)
        assertEquals(0, pages[1].height)
    }

    @Test
    fun `missing urls are null-safe`() {
        val illust = Illust(id = 3L, page_count = 1)
        val pages = illust.toPages()
        assertEquals(1, pages.size)
        assertNull(pages[0].displayUrl)
        assertNull(pages[0].originalUrl)
    }
}
