package com.pixiv.reader.core.network.novel

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SeriesChapterFetcherTest {
    @Test
    fun `目录和导出共用的默认上限允许读完两百页`() = runTest {
        val chapters = fetchAllSeriesPages { cursor ->
            val page = (cursor ?: 0) + 1
            SeriesChapterPage(listOf(page), if (page < 200) "?last_order=$page" else null)
        }
        assertEquals((1..200).toList(), chapters)
    }


    @Test
    fun `在页数上限恰好结束时返回全部分册`() = runTest {
        val requestedCursors = mutableListOf<Int?>()
        val chapters = fetchAllSeriesPages(maxPages = 2) { cursor ->
            requestedCursors += cursor
            when (cursor) {
                null -> SeriesChapterPage(listOf("第一册"), "https://example.com/series?last_order=20")
                20 -> SeriesChapterPage(listOf("第二册"), null)
                else -> error("unexpected cursor: $cursor")
            }
        }

        assertEquals(listOf(null, 20), requestedCursors)
        assertEquals(listOf("第一册", "第二册"), chapters)
    }

    @Test
    fun `达到页数上限仍有游标时以不完整异常失败`() = runTest {
        var calls = 0
        val failure = runCatching {
            fetchAllSeriesPages(maxPages = 2) { cursor ->
                calls++
                SeriesChapterPage(listOf(cursor ?: 0), "https://example.com/series?last_order=${calls}")
            }
        }.exceptionOrNull()

        assertTrue(failure is SeriesChapterPaginationException)
        assertEquals(2, calls)
    }

    @Test
    fun `缺失或损坏的游标不会静默返回部分结果`() = runTest {
        for (nextUrl in listOf("https://example.com/series", "https://example.com/series?last_order=nope")) {
            val failure = runCatching {
                fetchAllSeriesPages(maxPages = 2) {
                    SeriesChapterPage(listOf(1), nextUrl)
                }
            }.exceptionOrNull()
            assertTrue("nextUrl=$nextUrl", failure is SeriesChapterPaginationException)
        }
    }

    @Test
    fun `空白游标保持原有的完整结束语义`() = runTest {
        for (nextUrl in listOf(null, "", "  ")) {
            assertEquals(listOf(1), fetchAllSeriesPages(maxPages = 1) {
                SeriesChapterPage(listOf(1), nextUrl)
            })
        }
    }

    @Test
    fun `重复或回环游标失败而不是无限翻页`() = runTest {
        val repeated = runCatching {
            fetchAllSeriesPages(maxPages = 5) { cursor ->
                SeriesChapterPage(listOf(cursor ?: 0), "https://example.com/series?last_order=7")
            }
        }.exceptionOrNull()
        assertTrue(repeated is SeriesChapterPaginationException)

        val cycle = runCatching {
            fetchAllSeriesPages(maxPages = 5) { cursor ->
                val next = if (cursor == 1) 2 else 1
                SeriesChapterPage(listOf(cursor ?: 0), "https://example.com/series?last_order=$next")
            }
        }.exceptionOrNull()
        assertTrue(cycle is SeriesChapterPaginationException)
    }
}
