package com.pixiv.reader.feature.discover.ui

import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchType
import com.pixiv.reader.feature.discover.state.projectedSearchSort
import org.junit.Assert.assertEquals
import org.junit.Test

class FilterOptionsTest {
    @Test fun premiumIllustrationSortsAreHiddenForNovelsAndFreeAccounts() {
        val shared = listOf("popular_preview", "date_desc", "date_asc", "popular_desc")
        val premium = shared + listOf("popular_male_desc", "popular_female_desc")
        assertEquals(premium, sortSpecs(SearchType.ILLUST, isPremium = true).map { it.value })
        assertEquals(shared, sortSpecs(SearchType.ILLUST, isPremium = false).map { it.value })
        assertEquals(shared, sortSpecs(SearchType.NOVEL, isPremium = false).map { it.value })
        val novel = sortSpecs(SearchType.NOVEL, isPremium = true)
        assertEquals(shared, novel.map { it.value })
        val projected = projectedSearchSort(SearchType.NOVEL, "popular_male_desc")
        assertEquals(SearchFilters().sort, novel[novel.indexOfValue(projected)].value)
    }
}
