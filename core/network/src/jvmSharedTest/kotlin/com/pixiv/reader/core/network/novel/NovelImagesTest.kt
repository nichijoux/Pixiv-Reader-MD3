package com.pixiv.reader.core.network.novel

import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.MetaPage
import com.pixiv.api.model.WebEmbeddedImage
import com.pixiv.api.model.WebIllust
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class NovelImagesTest {
    @Test fun quotedKeysAndEscapedBracesInLegacyPages() {
        val html = """<script>window.pixiv={"novel" : {"text":"}\"{","images":{"x":{"url":"x.jpg"}}}}</script>"""
        assertEquals(mapOf("uploadedimage:x" to "x.jpg"), extractHtmlEmbeddedImages(html))
        assertTrue(extractHtmlEmbeddedImages("window.pixiv={novel:null,other:{images:{}}}").isEmpty())
    }

    @Test fun anonymousUrlsWinOnlyWhenUsable() {
        val html = """<main><p>甲[uploadedimage:1][uploadedimage:2][uploadedimage:3]乙</p></main>
            <script>window.pixiv={novel:{"images":[{"id":"1","url":"html1"},
            {"novelImageId":"2","urls":{"1200x1200":" ","480mw":"html2"}}]}}</script>"""
        val chapter = parseOnlineNovel(html, mapOf(
            "1" to WebEmbeddedImage(urls = mapOf("1200x1200" to "", "240mw" to "web1"), url = "small"),
            "2" to null,
        ))
        assertEquals(listOf("web1", "html2", "uploadedimage:3"), chapter.images())
        assertEquals(listOf("html1", "html2", "uploadedimage:3"), parseOnlineNovel(html, null).images())
        assertEquals("甲\n乙", chapter.fullText)
    }

    @Test fun repeatedReferencesKeepSlotsAndPageNumbersButNeverLeakBetweenChapters() = runTest {
        val chapter = parseOnlineNovel(
            "<main><p>甲[pixivimage:1][pixivimage:2-2][pixivimage:2][pixivimage:2-2]" +
                "[pixivimage:3][pixivimage:2-9][pixivimage:1]乙</p></main>", null,
        )
        val web = mutableListOf<Long>()
        val detail = mutableListOf<Long>()
        val filled = resolvePixivImages(chapter, {
            web += it
            if (it == 3L) WebIllust(urls = mapOf("regular" to "", "original" to "web")) else null
        }, {
            detail += it
            if (it != 2L) null else Illust(image_urls = ImageUrls(large = "first"), meta_pages = listOf(
                MetaPage(), MetaPage(ImageUrls(large = " ", original = "second")),
            ))
        })
        assertEquals(listOf("pixivimage:1", "second", "first", "second", "web", "pixivimage:2-9", "pixivimage:1"),
            filled.images())
        assertEquals(listOf(1L, 2L, 3L), web)
        assertEquals(listOf(1L, 2L), detail)
        assertEquals(chapter.fullText, filled.fullText)
        assertEquals(chapter.textLength, filled.textLength)
        assertSame(chapter, resolvePixivImages(chapter, { null }, { null }))
    }

    @Test fun unavailableImageIsOptionalButCancellationStopsFallback() = runTest {
        assertNull(optionalNovelImage<String> { throw IOException() })
        val chapter = NovelDocument(listOf(NovelBlock.Image("pixivimage:42")), "")
        val failure = runCatching {
            resolvePixivImages(chapter, { optionalNovelImage { throw CancellationException() } },
                { error("取消后不应查询详情") })
        }.exceptionOrNull()
        assertTrue(failure is CancellationException)
    }

    private fun NovelDocument.images() = blocks.filterIsInstance<NovelBlock.Image>().map { it.url }
}
