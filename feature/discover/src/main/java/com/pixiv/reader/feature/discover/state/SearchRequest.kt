package com.pixiv.reader.feature.discover.state

enum class SearchMode {
    POPULAR_PREVIEW,
    PAGED,
}

/** 只向网络层传递当前标签实际支持的参数，原始筛选条件留在页面和常用搜索中。 */
data class SearchRequest(
    val requestWord: String,
    val mode: SearchMode,
    val effectiveSort: String?,
    val searchTarget: String?,
    val searchAiType: Int,
    val startDate: String?,
    val endDate: String?,
    val effectiveFilters: SearchFilters,
)

fun SearchFilters.needsClientFilter(): Boolean =
    aiType == AiFilter.AI_ONLY || r18Mode != R18Filter.ALL

fun matchesClientFilter(aiType: Int, xRestrict: Int?, f: SearchFilters): Boolean =
    (f.aiType != AiFilter.AI_ONLY || aiType == 2) && r18Accept(xRestrict, f.r18Mode)
