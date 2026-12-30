package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.common.model.PageController
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchContinuationTest {
    @Test
    fun `first page completely filtered still finds results on next page`() = runBlocking {
        val state = PageController<Int>()
        state.first(
            fetch = { PageBatch(emptyList(), "2") },
            fetchNext = { url ->
                assertEquals("2", url)
                PageBatch(listOf(42), null)
            },
        )

        state.loadMoreWhenSearchIsEmpty()

        assertEquals(listOf(42), state.items.value)
        assertFalse(state.hasMore.value)
    }

    @Test
    fun `empty pages stop after three requests while retaining the next cursor`() = runBlocking {
        val state = PageController<Int>()
        val requested = mutableListOf<String>()
        state.first(
            fetch = { PageBatch(emptyList(), "2") },
            fetchNext = { url ->
                requested += url
                if (url == "5") PageBatch(listOf(42), null) else PageBatch(emptyList(), (url.toInt() + 1).toString())
            },
        )

        state.loadMoreWhenSearchIsEmpty()

        assertEquals(listOf("2", "3", "4"), requested)
        assertTrue(state.items.value.isEmpty())
        assertTrue(state.hasMore.value)

        state.more()
        assertEquals(listOf(42), state.items.value)
    }

    @Test
    fun `an error stops automatic requests and manual retry keeps its cursor`() = runBlocking {
        val state = PageController<Int>()
        val requested = mutableListOf<String>()
        state.first(
            fetch = { PageBatch(emptyList(), "2") },
            fetchNext = { url ->
                requested += url
                if (requested.size == 1) error("Offline")
                PageBatch(listOf(42), null)
            },
        )

        state.loadMoreWhenSearchIsEmpty()

        assertEquals(listOf("2"), requested)
        assertEquals("Offline", state.error.value)
        state.more()
        assertEquals(listOf("2", "2"), requested)
        assertEquals(listOf(42), state.items.value)
    }
}
