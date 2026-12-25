package com.pixiv.reader.feature.manga

import com.pixiv.api.Pageable
import com.pixiv.reader.core.ui.state.PagedState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

private data class MangaTestPage<T>(
    override val items: List<T>,
    override val nextPageUrl: String? = null,
) : Pageable<T>

@OptIn(ExperimentalCoroutinesApi::class)
class MangaPagingTest {
    @Test fun successfulEmptyTabKeepsItsCursorAndFailedRefreshDoesNotClearAnotherTab() = runTest {
        val pages = MangaContentType.entries.associateWith { PagedState<Int>() }
        val gif = pages.getValue(MangaContentType.UGOIRA)
        val manga = pages.getValue(MangaContentType.MANGA)
        val next: suspend (String) -> Pageable<Int> = { MangaTestPage(listOf(it.toInt())) }
        assertTrue(gif.needsInitialLoad())
        gif.refreshPreserving({ MangaTestPage(emptyList(), "8") }, next)
        manga.refreshPreserving({ MangaTestPage(listOf(2), "5") }, next)
        assertFalse(gif.needsInitialLoad())
        assertTrue(manga.needsInitialLoad(refresh = true))
        assertTrue(manga.refreshPreserving({ error("offline") }, next).isFailure)
        gif.loadMore()
        manga.loadMore()
        assertEquals(listOf(8), gif.items.value)
        assertEquals(listOf(2, 5), manga.items.value)
        assertTrue(pages.getValue(MangaContentType.ILLUST).needsInitialLoad())
    }

    @Test
    fun `首载与刷新共用加载函数且刷新替换已有分页`() = runTest {
        val state = PagedState<Int>()
        var requests = 0
        val fetch: suspend () -> Pageable<Int> = {
            requests++
            if (requests == 1) MangaTestPage(listOf(1), "next") else MangaTestPage(listOf(9))
        }
        val fetchNext: suspend (String) -> Pageable<Int> = { MangaTestPage(listOf(2)) }

        state.loadFirstPage(refresh = false, fetch = fetch, fetchNext = fetchNext)
        state.loadMore()
        state.loadFirstPage(refresh = true, fetch = fetch, fetchNext = fetchNext)

        assertEquals(2, requests)
        assertEquals(listOf(9), state.items.value)
    }
}
