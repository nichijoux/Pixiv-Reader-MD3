package com.pixiv.reader.feature.reader.state

import com.pixiv.reader.core.network.novel.findNovelMarkerPage

import com.pixiv.api.model.MarkedNovel
import com.pixiv.api.model.Novel
import com.pixiv.api.model.NovelMarker
import com.pixiv.api.model.NovelMarkerResponse
import java.io.IOException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderMarkerLookupTest {
    @Test fun findsActiveMarkerAfterTheFirstPage() = runTest {
        val requests = mutableListOf<Map<String, String>>()
        val found = findNovelMarkerPage(7L) { cursor ->
            requests += cursor
            if (cursor.isEmpty()) {
                NovelMarkerResponse(
                    marked_novels = listOf(marked(1L, 4), marked(7L, 3, cancelled = true)),
                    next_url = "https://app-api.pixiv.net/v2/novel/markers?offset=30",
                )
            } else {
                NovelMarkerResponse(marked_novels = listOf(marked(7L, 11)))
            }
        }

        assertEquals(11, found)
        assertEquals(listOf(emptyMap<String, String>(), mapOf("offset" to "30")), requests)
    }

    @Test fun reportsAbsentOnlyAfterLastPageWasRead() = runTest {
        assertNull(findNovelMarkerPage(7L) { NovelMarkerResponse(marked_novels = listOf(marked(1L, 4))) })
    }

    @Test fun propagatesSecondPageFailureInsteadOfReportingNoMarker() = runTest {
        val cause = IOException("unavailable")
        val result = runCatching {
            findNovelMarkerPage(7L) { cursor ->
                if (cursor.isEmpty()) NovelMarkerResponse(next_url = "?offset=30") else throw cause
            }
        }
        assertSame(cause, result.exceptionOrNull())
    }

    @Test fun rejectsRepeatedCursorAndPageLimitAsIncompleteLookups() = runTest {
        var visits = 0
        val repeat = runCatching {
            findNovelMarkerPage(7L) {
                visits++
                NovelMarkerResponse(next_url = "?offset=30")
            }
        }
        assertEquals(2, visits)
        assertTrue(repeat.exceptionOrNull() is IOException)

        val limit = runCatching {
            findNovelMarkerPage(7L, maxPages = 1) { NovelMarkerResponse(next_url = "?offset=30") }
        }
        assertTrue(limit.exceptionOrNull() is IOException)
    }

    private fun marked(id: Long, page: Int, cancelled: Boolean = false) =
        MarkedNovel(Novel(id = id), NovelMarker(is_cancelled = cancelled, page = page))
}
