package com.pixiv.reader.feature.manga

import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MangaPagingTest {
    @Test fun successfulEmptyTabKeepsItsCursorAndFailedRefreshDoesNotClearAnotherTab() = runTest {
        val pages = MangaContentType.entries.associateWith { PageController<Int>() }
        val gif = pages.getValue(MangaContentType.UGOIRA)
        val manga = pages.getValue(MangaContentType.MANGA)
        val next: suspend (String) -> PageBatch<Int> = { PageBatch(listOf(it.toInt()), null) }
        assertTrue(gif.needsInitialLoad())
        gif.first({ PageBatch(emptyList(), "8") }, next, preserve = true)
        manga.first({ PageBatch(listOf(2), "5") }, next, preserve = true)
        assertFalse(gif.needsInitialLoad())
        assertTrue(manga.needsInitialLoad(refresh = true))
        assertTrue(manga.first({ error("offline") }, next, preserve = true).isFailure)
        gif.more()
        manga.more()
        assertEquals(listOf(8), gif.items.value)
        assertEquals(listOf(2, 5), manga.items.value)
        assertTrue(pages.getValue(MangaContentType.ILLUST).needsInitialLoad())
    }

    @Test
    fun `首载与刷新共用加载函数且刷新替换已有分页`() = runTest {
        val state = PageController<Int>()
        var requests = 0
        val fetch: suspend () -> PageBatch<Int> = {
            requests++
            if (requests == 1) PageBatch(listOf(1), "next") else PageBatch(listOf(9), null)
        }
        val fetchNext: suspend (String) -> PageBatch<Int> = { PageBatch(listOf(2), null) }

        state.first(fetch = fetch, fetchNext = fetchNext)
        state.more()
        state.reset()
        state.first(fetch = fetch, fetchNext = fetchNext)

        assertEquals(2, requests)
        assertEquals(listOf(9), state.items.value)
    }
}
