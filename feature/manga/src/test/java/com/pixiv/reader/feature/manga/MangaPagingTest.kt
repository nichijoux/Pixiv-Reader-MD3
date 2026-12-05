package com.pixiv.reader.feature.manga

import com.pixiv.api.Pageable
import com.pixiv.reader.core.network.paging.PagedState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

private data class MangaTestPage<T>(
    override val items: List<T>,
    override val nextPageUrl: String? = null,
) : Pageable<T>

@OptIn(ExperimentalCoroutinesApi::class)
class MangaPagingTest {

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
