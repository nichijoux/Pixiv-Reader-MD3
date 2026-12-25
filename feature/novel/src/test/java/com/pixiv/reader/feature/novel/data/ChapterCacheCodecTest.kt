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
        suspend fun export() = listOf(11L, 33L, 22L).mapIndexed { index, id ->
            loadExportChapter(cache, id, index) {
                fetched += id
                Novel(id = id, title = "章节$id") to doc
            }.first.id
        }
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
