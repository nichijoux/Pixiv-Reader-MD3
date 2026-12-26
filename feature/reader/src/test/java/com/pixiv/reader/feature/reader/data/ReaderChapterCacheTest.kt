package com.pixiv.reader.feature.reader.data

import com.pixiv.reader.core.network.novel.LoadedNovel
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.novel.model.NovelDocument
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ReaderChapterCacheTest {
    private val novel = Novel(id = 1, is_bookmarked = true)
    private val entry = LoadedNovel(novel, NovelDocument.EMPTY) { true }

    @Test fun switchingSessionSeparatesChaptersAndLatePreloads() {
        var generation = 1L
        val caches = ReaderSessionCaches { generation }
        val old = caches.current()
        old.chapters.put(1, entry)
        old.putToc(2, listOf(novel))
        assertSame(entry, caches.current().chapters[1])
        generation++
        val next = caches.current()
        old.chapters.put(3, entry)
        assertNull(next.chapters[1])
        assertNull(next.chapters[3])
        assertNull(next.getToc(2))
        generation++
        assertNotSame(old, caches.current())
    }

    @Test fun expiredWebSessionDropsCachedImagesAndCannotReplaceNewerPreload() {
        var version = 1
        val cache = ReaderSessionCaches { 1L }.current()
        cache.chapters.put(1, entry) { version == 1 }
        cache.chapters.put(2, entry)
        version++
        assertNull(cache.chapters[1])
        assertSame(entry, cache.chapters[2])
        val fresh = entry.copy(document = NovelDocument(emptyList(), "第二版"))
        cache.chapters.put(1, fresh) { version == 2 }
        cache.chapters.put(1, entry) { version == 1 }
        assertSame(fresh, cache.chapters[1])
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
