package com.pixiv.reader.feature.discover.state

internal enum class TabLoadPhase {
    IDLE,
    LOADING,
    READY,
    ERROR,
}

internal data class TabSearchStatus(
    val plan: SearchPlan? = null,
    val phase: TabLoadPhase = TabLoadPhase.IDLE,
) {
    val isPopularPreview: Boolean
        get() = plan?.mode == SearchMode.POPULAR_PREVIEW
}

/**
 * 单个 Tab 的不可变搜索计划：由原始筛选纯函数投影生成，不篡改全局筛选配置；
 * 其结构相等性直接作为该 Tab 的会话级缓存键。
 */
internal data class SearchPlan(
    val type: SearchType,
    val rawWord: String,
    val requestWord: String,
    val mode: SearchMode,
    val effectiveSort: String?,
    val searchTarget: String?,
    val searchAiType: Int,
    val startDate: String?,
    val endDate: String?,
    val effectiveFilters: SearchFilters,
    val savedSnapshot: SavedSearch,
)

// 插画接口不接受 text/keyword，小说接口不接受 title_and_caption，跨类型传参会 400
internal val ILLUST_SEARCH_TARGETS = setOf(
    "partial_match_for_tags",
    "exact_match_for_tags",
    "title_and_caption",
)

internal val NOVEL_SEARCH_TARGETS = setOf(
    "partial_match_for_tags",
    "exact_match_for_tags",
    "text",
    "keyword",
)

internal val ALL_SEARCH_TARGETS = ILLUST_SEARCH_TARGETS + NOVEL_SEARCH_TARGETS

private val PREMIUM_SORTS = setOf("popular_desc", "popular_male_desc", "popular_female_desc")
private val ILLUST_ONLY_SORTS = setOf("popular_male_desc", "popular_female_desc")

internal fun projectedSearchTarget(type: SearchType, searchTarget: String): String {
    val allowed = if (type == SearchType.NOVEL) NOVEL_SEARCH_TARGETS else ILLUST_SEARCH_TARGETS
    return searchTarget.takeIf { it in allowed } ?: "partial_match_for_tags"
}

internal fun projectedSearchSort(type: SearchType, sort: String): String =
    if (type == SearchType.NOVEL && sort in ILLUST_ONLY_SORTS) "popular_desc" else sort

internal fun buildSearchPlan(
    rawWord: String,
    type: SearchType,
    filters: SearchFilters,
    isPremium: Boolean,
    dateRange: (String?) -> Pair<String?, String?>?,
): SearchPlan {
    val trimmed = rawWord.trim()
    if (type == SearchType.USER) {
        val empty = SearchFilters()
        return SearchPlan(
            type = SearchType.USER,
            rawWord = trimmed,
            requestWord = trimmed,
            mode = SearchMode.PAGED,
            effectiveSort = null,
            searchTarget = null,
            searchAiType = 0,
            startDate = null,
            endDate = null,
            effectiveFilters = empty,
            savedSnapshot = SavedSearch(trimmed, SearchType.USER, empty),
        )
    }

    val projectedTarget = projectedSearchTarget(type, filters.searchTarget)
    val projectedSort = projectedSearchSort(type, filters.sort)
    val projectedFilters = when (type) {
        SearchType.ILLUST -> filters.copy(
            sort = projectedSort,
            searchTarget = projectedTarget,
            contentType = contentTypeQuery(filters.contentType),
            genre = null,
            bodyLengthUnit = null,
            bodyLengthMin = null,
            bodyLengthMax = null,
            isOriginalOnly = null,
            isReplaceableOnly = null,
        )
        SearchType.NOVEL -> filters.copy(
            sort = projectedSort,
            searchTarget = projectedTarget,
            tool = null,
            ratioPattern = null,
            resolutionBucket = null,
            contentType = null,
        )
        SearchType.USER -> SearchFilters()
    }
    val savedSnapshot = SavedSearch(trimmed, type, projectedFilters)

    // 「Xusers入り」拼入请求以支持非会员收藏量过滤，历史仍只记原始词
    val keywordSuffix = projectedFilters.keywordUsersBucket?.let { " ${it}users入り" } ?: ""
    val requestWord = trimmed + keywordSuffix

    // pixiv API：title_and_caption 与 date_* 组合会返回 400，统一降级为 popular_desc
    val sort = if (projectedTarget == "title_and_caption" &&
        (projectedSort == "date_desc" || projectedSort == "date_asc")
    ) {
        "popular_desc"
    } else {
        projectedSort
    }

    // 非会员用 popular_* 调普通搜索会 400；热门预览缺少的筛选改用可分页搜索
    val usePopularPreview = sort == "popular_preview" || (sort in PREMIUM_SORTS && !isPremium)
    val requiresPagedSearch = projectedFilters.aiType == AiFilter.AI_ONLY ||
        projectedFilters.r18Mode != R18Filter.ALL ||
        if (type == SearchType.NOVEL) {
            projectedFilters.bookmarkNumMin != null ||
                projectedFilters.genre != null ||
                projectedFilters.lang != null ||
                projectedFilters.aiType == AiFilter.HUMAN_ONLY ||
                projectedFilters.isOriginalOnly == true ||
                projectedFilters.isReplaceableOnly == true ||
                (projectedFilters.bodyLengthUnit != null &&
                    (projectedFilters.bodyLengthMin != null || projectedFilters.bodyLengthMax != null))
        } else {
            projectedFilters.resolutionBucket != null || contentTypeQuery(projectedFilters.contentType) != null
        }

    val effectiveSort = when {
        usePopularPreview && requiresPagedSearch ->
            if (projectedTarget == "title_and_caption") null else "date_desc"
        usePopularPreview -> "popular_preview"
        else -> sort
    }
    val mode = if (effectiveSort == "popular_preview") SearchMode.POPULAR_PREVIEW else SearchMode.PAGED

    // 默认档 partial_match_for_tags 不传 search_target，让服务端合并 tag 与标题命中
    val searchTarget = projectedTarget.takeUnless { it == "partial_match_for_tags" }
    // 服务端 search_ai_type 仅支持 0/1，「仅看 AI」需发 0 后在客户端按 ai_type==2 过滤
    val searchAiType = if (projectedFilters.aiType == AiFilter.HUMAN_ONLY) 1 else 0
    val computed = dateRange(projectedFilters.durationBucket)
    val startDate = computed?.first ?: projectedFilters.startDate
    val endDate = computed?.second ?: projectedFilters.endDate

    val hasBodyBounds = projectedFilters.bodyLengthMin != null || projectedFilters.bodyLengthMax != null
    val normalizedFilters = projectedFilters.copy(
        durationBucket = null,
        startDate = startDate,
        endDate = endDate,
        contentType = contentTypeQuery(projectedFilters.contentType),
        bodyLengthUnit = if (hasBodyBounds) projectedFilters.bodyLengthUnit else null,
        isOriginalOnly = projectedFilters.isOriginalOnly?.takeIf { it },
        isReplaceableOnly = projectedFilters.isReplaceableOnly?.takeIf { it },
    )

    return SearchPlan(
        type = type,
        rawWord = trimmed,
        requestWord = requestWord,
        mode = mode,
        effectiveSort = effectiveSort,
        searchTarget = searchTarget,
        searchAiType = searchAiType,
        startDate = startDate,
        endDate = endDate,
        effectiveFilters = normalizedFilters,
        savedSnapshot = savedSnapshot,
    )
}

internal fun SearchPlan.toRequest() = SearchRequest(
    requestWord = requestWord,
    mode = mode,
    effectiveSort = effectiveSort,
    searchTarget = searchTarget,
    searchAiType = searchAiType,
    startDate = startDate,
    endDate = endDate,
    effectiveFilters = effectiveFilters,
)
