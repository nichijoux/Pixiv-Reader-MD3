package com.pixiv.reader.feature.discover.state

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchFilterSortTest {
    @Test
    fun `时间排序回退匹配方式并保留其他筛选`() {
        val filters = SearchFilters(searchTarget = "title_and_caption", bookmarkNumMin = 100)
        assertEquals("partial_match_for_tags", filters.withSort("date_desc").searchTarget)
        assertEquals("date_asc", filters.withSort("date_asc").sort)
        assertEquals(100, filters.withSort("date_asc").bookmarkNumMin)
        assertEquals(filters, filters.withSort("popular_desc"))
    }
}
