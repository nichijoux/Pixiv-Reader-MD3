package com.pixiv.reader.feature.discover.state

import org.junit.Assert.assertEquals
import org.junit.Test

class SearchFilterSortTest {
    @Test
    fun legacyFiltersAndIncompleteSearches() {
        val raw = """[null,{},{"keyword":"fox","type":"NOVEL","filters":{"aiType":1,"r18Mode":2,"sort":null}},
            {"keyword":"sky","type":"unknown","filters":{"aiType":"unknown","r18Mode":null}}]"""
        val items = decodeSearchHistory(raw, com.google.gson.Gson())
        assertEquals(listOf("fox", "sky"), items.map { it.keyword })
        assertEquals(SearchType.NOVEL, items.first().type)
        assertEquals(SearchFilters(aiType = AiFilter.HUMAN_ONLY, r18Mode = R18Filter.R18_ONLY), items.first().filters)
        assertEquals(SearchFilters(), items.last().filters)
    }

    @Test
    fun `时间排序回退匹配方式并保留其他筛选`() {
        val filters = SearchFilters(searchTarget = "title_and_caption", bookmarkNumMin = 100)
        assertEquals("partial_match_for_tags", filters.withSort("date_desc").searchTarget)
        assertEquals("date_asc", filters.withSort("date_asc").sort)
        assertEquals(100, filters.withSort("date_asc").bookmarkNumMin)
        assertEquals(filters, filters.withSort("popular_desc"))
    }
}
