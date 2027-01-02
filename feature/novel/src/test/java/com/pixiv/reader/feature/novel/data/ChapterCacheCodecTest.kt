package com.pixiv.reader.feature.novel.data

import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.rules.TemporaryFolder
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Novel
import com.pixiv.api.model.Series
import com.pixiv.api.model.User
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChapterCacheCodecTest {
    @get:Rule val directory = TemporaryFolder()

    @Test fun retryLoadsOnlyTheMissingOrMismatchedSlot() = runTest {
        val cache = directory.newFolder()
        val fetched = mutableListOf<Long>()
        val doc = NovelDocument(listOf(NovelBlock.Paragraph("正文", 0, 2)), "正文")
        suspend fun export() = chapterCheckpoints(cache).read(listOf(11L, 33L, 22L)) { _, id ->
            fetched += id
            Novel(id = id, title = "章节$id") to doc
        }.map { it.first.id }
        assertEquals(listOf(11L, 33L, 22L), export())
        fetched.clear()
        cache.resolve("chapter_1_33.json").delete()
        assertEquals(listOf(11L, 33L, 22L), export())
        assertEquals(listOf(33L), fetched)
        fetched.clear()
        cache.resolve("chapter_2_22.json").writeText(encodeChapterCache(Novel(11), doc))
        cache.resolve("chapter_0_11.json").writeText(encodeChapterCache(Novel(11), doc.copy(fullText = "错章")))
        assertEquals(listOf(11L, 33L, 22L), export())
        assertEquals(listOf(11L, 22L), fetched)
        fetched.clear()
        export()
        assertEquals(emptyList<Long>(), fetched)
    }

    @Test fun damagedImageBlockReloadsOnlyItsChapterAndKeepsImageOnlyNeighbors() = runTest {
        val cache = directory.newFolder()
        val fetched = mutableListOf<Long>()
        val image = NovelBlock.Image("https://example.invalid/1.jpg")
        val pictures = NovelDocument(listOf(image), "")
        val mixed = NovelDocument(listOf(NovelBlock.Paragraph("书", 0, 1), image), "书")
        suspend fun read() = chapterCheckpoints(cache).read(listOf(1L, 2L)) { _, id ->
            fetched += id
            Novel(id = id) to if (id == 1L) pictures else mixed
        }.map { it.second }
        val expected = listOf(pictures, mixed)
        assertEquals(expected, read())
        val second = cache.resolve("chapter_1_2.json")
        second.writeText(second.readText().replace("""\"type\":\"i\"""", """\"type\":\"?\""""))
        fetched.clear()
        assertEquals(expected, read())
        assertEquals(listOf(2L), fetched)
        fetched.clear()
        assertEquals(expected, read())
        assertEquals(emptyList<Long>(), fetched)
    }

    @Test
    fun resumeKeepsChapterTextAndExportMetadata() {
        val novel = Novel(
            id = 11,
            title = "序章",
            user = User(id = 23, name = "作者", profile_image_urls = ImageUrls(medium = "avatar")),
            series = Series(3, "系列"),
            image_urls = ImageUrls(medium = "cover"),
        )
        val document = NovelDocument(listOf(NovelBlock.Paragraph("正文", 0, 2)), "正文")
        val restored = decodeChapterCache(encodeChapterCache(novel, document))
        assertEquals(novel to document, restored)
    }

    @Test
    fun damagedCheckpointRequiresReload() {
        assertNull(decodeChapterCache("{"))
        assertNull(decodeChapterCache("""{"id":11,"document":"broken"}"""))
    }
}
