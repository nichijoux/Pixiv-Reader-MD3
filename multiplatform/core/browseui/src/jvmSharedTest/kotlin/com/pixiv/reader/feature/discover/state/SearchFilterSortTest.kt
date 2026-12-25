package com.pixiv.reader.feature.discover.state

import kotlin.test.assertEquals
import kotlin.test.Test

class SearchFilterSortTest {
    @Test fun reopeningRelativeConditionDiscardedStoredDayAndRetainsOriginalWord() {
        val raw = """[null,{"keyword":" 山 ","type":"NOVEL","filters":{"durationBucket":"LastWeek",
            "startDate":"2000-01-01","aiType":1}},{"keyword":"山","type":"NOVEL",
            "filters":{"durationBucket":"LastWeek","aiType":"HUMAN_ONLY"}}]"""
        val search = decodeSearchHistory(raw, com.google.gson.Gson()).single()
        assertEquals("山", search.keyword)
        assertEquals(null, search.filters.startDate)
        val date = java.time.LocalDate.of(2026, 12, 31)
        val plans = listOf(date, date.plusDays(1)).map { day ->
            resolveSearchPlan(search.keyword, search.type, search.filters, isPremium = false, today = day)
        }
        assertEquals(listOf("2026-12-24", "2026-12-25"), plans.map { it.startDate })
        assertEquals(listOf(search, search), plans.map { it.savedSnapshot })
    }

    @Test fun fixedDatesAndOriginalSortSurviveRestoreAndOlderUndoCannotEvictNewerConditions() {
        val gson = com.google.gson.Gson()
        val custom = SearchFilters(startDate = "2025-01-01", endDate = "2025-12-31", keywordUsersBucket = 30)
        val items = (1..23).map { SavedSearch("day $it", SearchType.ILLUST, custom) }
        val saved = decodeSearchHistory(gson.toJson(listOf(items.first()) + items), gson)
        assertEquals(items.take(20), saved)
        val changed = saved.withSavedSearch(items[5], true)
        assertEquals(items[5], changed.first())
        assertEquals(20, changed.distinct().size)
        val removed = changed.withSavedSearch(items[5], false)
        assertEquals(changed, removed.withSavedSearch(items[5], true, restoring = true))
        val newer = removed.withSavedSearch(items.last(), true)
        assertEquals(newer, newer.withSavedSearch(items[5], true, restoring = true))
        assertEquals(saved, saved.withSavedSearch(items[5], true, restoring = true))
        val plan = resolveSearchPlan(saved.first().keyword, SearchType.ILLUST, saved.first().filters, false)
        assertEquals("day 1 30users入り", plan.requestWord)
        assertEquals(items.first(), plan.savedSnapshot)
        assertEquals("2025-01-01", plan.startDate)
        assertEquals("2025-12-31", plan.endDate)
    }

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
