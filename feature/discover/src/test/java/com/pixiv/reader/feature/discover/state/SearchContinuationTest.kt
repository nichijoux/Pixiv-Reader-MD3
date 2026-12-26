package com.pixiv.reader.feature.discover.state

import com.pixiv.api.Pageable
import com.pixiv.reader.core.ui.state.PagedState
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchContinuationTest {
    private data class Page(
        override val items: List<Int>,
        override val nextPageUrl: String? = null,
    ) : Pageable<Int>

    @Test
    fun `first page completely filtered still finds results on next page`() = runBlocking {
        val state = PagedState<Int>()
        state.loadInitial(
            fetch = { Page(emptyList(), "2") },
            fetchNext = { url ->
                assertEquals("2", url)
                Page(listOf(42))
            },
        )

        state.controller.loadMoreWhenSearchIsEmpty()

        assertEquals(listOf(42), state.items.value)
        assertFalse(state.hasMore.value)
    }

    @Test
    fun `empty pages stop after three requests while retaining the next cursor`() = runBlocking {
        val state = PagedState<Int>()
        val requested = mutableListOf<String>()
        state.loadInitial(
            fetch = { Page(emptyList(), "2") },
            fetchNext = { url ->
                requested += url
                if (url == "5") Page(listOf(42)) else Page(emptyList(), (url.toInt() + 1).toString())
            },
        )

        state.controller.loadMoreWhenSearchIsEmpty()

        assertEquals(listOf("2", "3", "4"), requested)
        assertTrue(state.items.value.isEmpty())
        assertTrue(state.hasMore.value)

        state.loadMore()
        assertEquals(listOf(42), state.items.value)
    }

    @Test
    fun `an error stops automatic requests and manual retry keeps its cursor`() = runBlocking {
        val state = PagedState<Int>()
        val requested = mutableListOf<String>()
        state.loadInitial(
            fetch = { Page(emptyList(), "2") },
            fetchNext = { url ->
                requested += url
                if (requested.size == 1) error("Offline")
                Page(listOf(42))
            },
        )

        state.controller.loadMoreWhenSearchIsEmpty()

        assertEquals(listOf("2"), requested)
        assertEquals("Offline", state.error.value)
        state.loadMore()
        assertEquals(listOf("2", "2"), requested)
        assertEquals(listOf(42), state.items.value)
    }
}
