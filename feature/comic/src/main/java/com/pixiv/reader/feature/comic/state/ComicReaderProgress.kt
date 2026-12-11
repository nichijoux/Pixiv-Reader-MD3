package com.pixiv.reader.feature.comic.state

import androidx.compose.foundation.lazy.LazyListLayoutInfo

internal fun comicPageAtViewportCenter(
    layout: LazyListLayoutInfo,
    firstVisiblePage: Int,
    pageCount: Int,
): Int {
    val center = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
    val centeredIndex = layout.visibleItemsInfo.lastOrNull { it.offset <= center }?.index
    return (centeredIndex ?: firstVisiblePage).coerceIn(0, (pageCount - 1).coerceAtLeast(0))
}
