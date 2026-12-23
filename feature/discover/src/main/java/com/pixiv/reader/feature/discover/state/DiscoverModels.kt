package com.pixiv.reader.feature.discover.state

import androidx.annotation.Keep
import androidx.annotation.StringRes
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.feature.discover.R as DiscoverR

@Keep
enum class SearchType(@param:StringRes val labelRes: UiStringId) {
    ILLUST(DiscoverR.string.search_type_illust),
    NOVEL(DiscoverR.string.search_type_novel),
    USER(DiscoverR.string.search_type_user),
}

// 时间排序与标题简介匹配互斥，组合提交会返回 400。
internal fun SearchFilters.withSort(sort: String): SearchFilters =
    if (sort == "date_desc" || sort == "date_asc") {
        copy(sort = sort, searchTarget = "partial_match_for_tags")
    } else {
        copy(sort = sort)
    }

@Keep
internal data class SavedSearch(val keyword: String, val type: SearchType, val filters: SearchFilters)
