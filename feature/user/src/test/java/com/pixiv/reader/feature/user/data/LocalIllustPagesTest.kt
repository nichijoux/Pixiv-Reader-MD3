package com.pixiv.reader.feature.user.data

import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LocalIllustPagesTest {
    @get:Rule val folder = TemporaryFolder()

    private val dir get() = folder.root.resolve("Downloads/pixiv_42").apply { mkdirs() }
    private val entry get() = DownloadEntryEntity(
        targetId = 42,
        targetType = "illust",
        status = DownloadEntryEntity.STATUS_DONE,
        localPath = dir.path,
        pageCount = 12,
        coverUrl = "https://example.invalid/not-a-local-page.jpg",
    )

    private fun write(name: String) = dir.resolve(name).apply { writeBytes(byteArrayOf(1)) }
    private fun open(record: DownloadEntryEntity = entry) = localIllustPages(folder.root, record)

    @Test
    fun offlineEntryUsesOnlyReadablePublishedPagesInNumericOrder() {
        listOf("p_10.jpg", "p_2.jpg", "p_2.jpg.part", "p_3.jpg.part", "p_4.jpg.bak", "p_0.jpg",
            "p_01.jpg", "p_13.jpg", "cover.jpg").forEach { write(it) }
        dir.resolve("p_5.jpg").createNewFile()
        dir.resolve("p_6.jpg").mkdir()
        val album = open()
        assertEquals(listOf(2, 10), album.pages.map { it.number })
        assertEquals(12, album.total)
        assertEquals(listOf(2), localIllustPages(folder.root, entry, coverOnly = true).pages.map { it.number })
        val unknown = open(entry.copy(pageCount = 0))
        assertEquals(listOf(2, 10, 13), unknown.pages.map { it.number })
        assertEquals(13, unknown.total)
        assertEquals(2, open(entry.copy(status = DownloadEntryEntity.STATUS_FAILED)).pages.size)
    }

    @Test
    fun coldReopenResumesOriginalNumberAfterOtherPagesAreAddedOrRemoved() {
        write("p_1.jpg")
        val third = write("p_3.jpg")
        write("p_4.jpg")
        open().savePosition(1)
        write("p_2.jpg")
        val more = open()
        assertEquals(3, more.pages[more.initialIndex].number)
        assertTrue(third.delete())
        val fewer = open()
        assertEquals(4, fewer.pages[fewer.initialIndex].number)
        fewer.savePosition(0)
        assertEquals(0, open().initialIndex)
        dir.resolve(".last-read").writeText("malformed")
        assertEquals(0, open().initialIndex)
    }

    @Test
    fun singlePageUsesExactOriginalIndexAndDoesNotReplaceFullWorkProgress() {
        write("p_1.jpg")
        write("p_2.jpg")
        write("p_8.jpg")
        open().savePosition(2)
        val record = entry.copy(payloadJson = """{"downloadPageIndex":1}""")
        val single = open(record)
        assertTrue(single.singlePage)
        assertEquals(single.pages, open(entry.copy(scopeKey = "page:1")).pages)
        assertTrue(open(record.copy(scopeKey = "page:0")).pages.isEmpty())
        assertEquals(listOf(2), single.pages.map { it.number })
        assertEquals(single.pages, localIllustPages(folder.root, record, coverOnly = true).pages)
        single.savePosition(0)
        assertEquals(2, open().initialIndex)
        for (index in listOf("4", "12", "-1", "2147483647", "null")) {
            assertTrue(open(entry.copy(payloadJson = """{"downloadPageIndex":$index}""")).pages.isEmpty())
        }
    }

    @Test
    fun cannotFallBackToThumbnailOtherDirectoryOrOtherDownloadType() {
        assertTrue(entry.useLocalImages())
        assertTrue(open().pages.isEmpty())
        write("p_1.jpg")
        assertTrue(open(entry.copy(localPath = folder.root.path)).pages.isEmpty())
        assertTrue(open(entry.copy(targetId = 99)).pages.isEmpty())
        assertFalse(entry.copy(targetType = "ugoira").useLocalImages())
        assertFalse(entry.copy(targetType = "novel").useLocalImages())
        assertTrue(localIllustPages(folder.root, null).pages.isEmpty())
    }
}
