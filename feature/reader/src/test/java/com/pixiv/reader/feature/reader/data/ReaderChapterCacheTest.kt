package com.pixiv.reader.feature.reader.data

import com.pixiv.api.model.Novel
import com.pixiv.reader.core.novel.model.NovelDocument
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ReaderChapterCacheTest {
    private val novel = Novel(id = 1, is_bookmarked = true)
    private val entry = ReaderChapterCache.Entry(novel, NovelDocument.EMPTY)

    @Test fun switchingSessionSeparatesChaptersAndLatePreloads() {
        var generation = 1L
        val caches = ReaderSessionCaches { generation }
        val old = caches.current()
        old.putChapter(1, entry)
        old.putToc(2, listOf(novel))
        assertSame(entry, caches.current().getChapter(1))
        generation++
        val next = caches.current()
        old.putChapter(3, entry)
        assertNull(next.getChapter(1))
        assertNull(next.getChapter(3))
        assertNull(next.getToc(2))
        generation++
        assertNotSame(old, caches.current())
    }

    @Test fun seriesEvictionKeepsRecentlyReadDirectory() {
        val cache = ReaderSessionCaches { 1L }.current()
        val toc = listOf(novel)
        for (id in 1L..6L) cache.putToc(id, toc)
        cache.getToc(1)
        cache.putToc(7, toc)
        assertSame(toc, cache.getToc(1))
        assertNull(cache.getToc(2))
    }
}
