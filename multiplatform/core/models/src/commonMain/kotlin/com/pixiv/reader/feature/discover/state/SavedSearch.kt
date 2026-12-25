package com.pixiv.reader.feature.discover.state

enum class SearchType { ILLUST, NOVEL, USER }

data class SavedSearch(val keyword: String, val type: SearchType, val filters: SearchFilters)

// 插画接口不接受 text/keyword，小说接口不接受 title_and_caption，跨类型传参会 400
private val ILLUST_SEARCH_TARGETS = setOf(
    "partial_match_for_tags",
    "exact_match_for_tags",
    "title_and_caption",
)

private val NOVEL_SEARCH_TARGETS = setOf(
    "partial_match_for_tags",
    "exact_match_for_tags",
    "text",
    "keyword",
)

val ALL_SEARCH_TARGETS = ILLUST_SEARCH_TARGETS + NOVEL_SEARCH_TARGETS

private val ILLUST_ONLY_SORTS = setOf("popular_male_desc", "popular_female_desc")

fun projectedSearchTarget(type: SearchType, searchTarget: String): String {
    val allowed = if (type == SearchType.NOVEL) NOVEL_SEARCH_TARGETS else ILLUST_SEARCH_TARGETS
    return searchTarget.takeIf { it in allowed } ?: "partial_match_for_tags"
}

fun projectedSearchSort(type: SearchType, sort: String): String =
    if (type == SearchType.NOVEL && sort in ILLUST_ONLY_SORTS) "popular_desc" else sort

fun savedSearch(word: String, type: SearchType, filters: SearchFilters, relative: Boolean): SavedSearch {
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
    val saved = if (relative && (projectedFilters.startDate != null || projectedFilters.endDate != null)) {
        projectedFilters.copy(startDate = null, endDate = null)
    } else projectedFilters
    return SavedSearch(word.trim(), type, saved)
}

const val SAVED_SEARCH_LIMIT = 20

fun List<SavedSearch>.withSavedSearch(item: SavedSearch, saved: Boolean, restoring: Boolean = false): List<SavedSearch> {
    if (restoring && (size >= SAVED_SEARCH_LIMIT || item in this)) return this
    val others = filterNot { it == item }
    return if (saved) (listOf(item) + others).take(SAVED_SEARCH_LIMIT) else others
}
