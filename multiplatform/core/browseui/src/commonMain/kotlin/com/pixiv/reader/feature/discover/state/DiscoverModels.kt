package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.shared.resources.*

val SearchType.labelRes: UiStringId
    get() = when (this) {
        SearchType.ILLUST -> Res.string.search_type_illust
        SearchType.NOVEL -> Res.string.search_type_novel
        SearchType.USER -> Res.string.search_type_user
    }

// 时间排序与标题简介匹配互斥，组合提交会返回 400。
fun SearchFilters.withSort(sort: String): SearchFilters =
    if (sort == "date_desc" || sort == "date_asc") {
        copy(sort = sort, searchTarget = "partial_match_for_tags")
    } else {
        copy(sort = sort)
    }
