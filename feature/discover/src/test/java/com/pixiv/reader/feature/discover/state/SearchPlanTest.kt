package com.pixiv.reader.feature.discover.state

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SearchPlanTest {

    private val today = LocalDate.of(2026, 12, 14)

    @Test
    fun `非会员筛选下作品与小说各自独立推导热门预览或普通分页`() {
        val bookmarkFilters = SearchFilters(sort = "popular_desc", bookmarkNumMin = 100)
        val illustPlan = resolveSearchPlan("cat", SearchType.ILLUST, bookmarkFilters, isPremium = false, today = today)
        val novelPlan = resolveSearchPlan("cat", SearchType.NOVEL, bookmarkFilters, isPremium = false, today = today)

        assertEquals(SearchMode.POPULAR_PREVIEW, illustPlan.mode)
        assertEquals(SearchMode.PAGED, novelPlan.mode)
        assertEquals("date_desc", novelPlan.effectiveSort)
        // 常用搜索快照保留用户原始排序意图，不替换为内部降级值
        assertEquals("popular_desc", illustPlan.savedSnapshot.filters.sort)
        assertEquals("popular_desc", novelPlan.savedSnapshot.filters.sort)

        val resFilters = SearchFilters(sort = "popular_desc", resolutionBucket = "Above3000")
        val illustResPlan = resolveSearchPlan("cat", SearchType.ILLUST, resFilters, isPremium = false, today = today)
        val novelResPlan = resolveSearchPlan("cat", SearchType.NOVEL, resFilters, isPremium = false, today = today)

        assertEquals(SearchMode.PAGED, illustResPlan.mode)
        assertEquals(SearchMode.POPULAR_PREVIEW, novelResPlan.mode)
    }

    @Test
    fun `跨类型筛选投影不破坏原始配置且不误失效其他 Tab 缓存键`() {
        val base = SearchFilters(searchTarget = "title_and_caption", sort = "popular_male_desc")
        val illustBase = resolveSearchPlan("cat", SearchType.ILLUST, base, isPremium = true, today = today)
        val novelBase = resolveSearchPlan("cat", SearchType.NOVEL, base, isPremium = true, today = today)
        val userBase = resolveSearchPlan("cat", SearchType.USER, base, isPremium = true, today = today)

        assertEquals("title_and_caption", illustBase.searchTarget)
        assertNull(novelBase.searchTarget) // 小说自动投影回默认 partial_match_for_tags
        assertEquals("popular_desc", novelBase.effectiveSort) // 小说回退插画专属热门排序

        // 修改插画专属筛选，仅插画计划变化，小说与用户缓存键保持一致
        val illustOnlyChanged = base.copy(tool = "CLIP STUDIO PAINT", resolutionBucket = "Above3000")
        assertNotEquals(
            illustBase,
            resolveSearchPlan("cat", SearchType.ILLUST, illustOnlyChanged, isPremium = true, today = today),
        )
        assertEquals(
            novelBase,
            resolveSearchPlan("cat", SearchType.NOVEL, illustOnlyChanged, isPremium = true, today = today),
        )
        assertEquals(
            userBase,
            resolveSearchPlan("cat", SearchType.USER, illustOnlyChanged, isPremium = true, today = today),
        )

        // 修改小说专属筛选，仅小说计划变化，插画与用户缓存键保持一致
        val novelOnlyChanged = base.copy(genre = 1, isOriginalOnly = true, bodyLengthUnit = 0, bodyLengthMin = 5000)
        assertEquals(
            illustBase,
            resolveSearchPlan("cat", SearchType.ILLUST, novelOnlyChanged, isPremium = true, today = today),
        )
        assertNotEquals(
            novelBase,
            resolveSearchPlan("cat", SearchType.NOVEL, novelOnlyChanged, isPremium = true, today = today),
        )
        assertEquals(
            userBase,
            resolveSearchPlan("cat", SearchType.USER, novelOnlyChanged, isPremium = true, today = today),
        )
    }

    @Test
    fun `小说专属匹配方式在插画与用户投影下回退但不影响小说自身`() {
        val novelText = SearchFilters(searchTarget = "text")
        val illustPlan = resolveSearchPlan("cat", SearchType.ILLUST, novelText, isPremium = false, today = today)
        val novelPlan = resolveSearchPlan("cat", SearchType.NOVEL, novelText, isPremium = false, today = today)

        assertNull(illustPlan.searchTarget)
        assertEquals("text", novelPlan.searchTarget)
    }

    @Test
    fun `等价内容类型与相对日期跨天缓存键行为正确`() {
        val defaultContent = SearchFilters(contentType = null)
        val allContent = SearchFilters(contentType = "illust_and_manga_and_ugoira")
        assertEquals(
            resolveSearchPlan("cat", SearchType.ILLUST, defaultContent, isPremium = false, today = today),
            resolveSearchPlan("cat", SearchType.ILLUST, allContent, isPremium = false, today = today),
        )

        val lastWeek = SearchFilters(durationBucket = "LastWeek")
        val day1 = resolveSearchPlan("cat", SearchType.ILLUST, lastWeek, isPremium = false, today = today)
        val day2 = resolveSearchPlan("cat", SearchType.ILLUST, lastWeek, isPremium = false, today = today.plusDays(1))
        assertNotEquals(day1, day2)
        assertEquals("2026-12-07", day1.startDate)
        assertEquals("2026-12-14", day1.endDate)
    }

    @Test
    fun `标题简介模式下切换最新排序可正确退出热门预览`() {
        val before = SearchFilters(sort = "popular_desc", searchTarget = "title_and_caption")
        val after = before.withSort("date_desc")
        val plan = resolveSearchPlan("cat", SearchType.ILLUST, after, isPremium = false, today = today)

        assertEquals(SearchMode.PAGED, plan.mode)
        assertEquals("date_desc", plan.effectiveSort)
        assertNull(plan.searchTarget)
    }
}
