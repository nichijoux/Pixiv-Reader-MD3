package com.pixiv.reader.core.common.model

import com.pixiv.reader.feature.discover.state.SearchType

enum class TagType(val search: SearchType) {
    ILLUST(SearchType.ILLUST),
    NOVEL(SearchType.NOVEL),
}
