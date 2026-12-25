package com.pixiv.reader.core.network.feed

import com.pixiv.api.model.IllustSeriesResp
import com.pixiv.api.model.NovelSeriesResp
import com.pixiv.api.network.AppApi

internal fun verifySeriesCursor(cursor: String, id: Long, novel: Boolean) {
    val url = pageAddress(cursor)
    val path = if (novel) "/v2/novel/series" else "/v1/illust/series"
    val parameter = if (novel) "series_id" else "illust_series_id"
    require(url.encodedPath == path && url.queryParameterValues(parameter).all { it?.toLongOrNull() == id })
}

private fun verifySeriesId(actual: Long?, expected: Long) {
    require(actual == null || actual == 0L || actual == expected)
}

suspend fun AppApi.novelSeriesPage(id: Long, cursor: String? = null): NovelSeriesResp {
    require(id > 0)
    val page = if (cursor == null) getNovelSeries(id) else {
        verifySeriesCursor(cursor, id, novel = true)
        getNextNovelSeriesDetail(cursor)
    }
    return page.checkedNovelSeries(id)
}

internal fun NovelSeriesResp.checkedNovelSeries(id: Long): NovelSeriesResp {
    verifySeriesId(novel_series_detail?.id, id)
    verifySeriesId(novel_series_first_novel?.series?.id, id)
    verifySeriesId(novel_series_latest_novel?.series?.id, id)
    val entries = items.distinctBy {
        requireNotNull(it)
        verifySeriesId(it.series?.id, id)
        require(it.id > 0)
        it.id
    }
    return copy(novels = entries)
}

suspend fun AppApi.mangaSeriesPage(id: Long, cursor: String? = null): IllustSeriesResp {
    require(id > 0)
    val page = if (cursor == null) getIllustSeries(id) else {
        verifySeriesCursor(cursor, id, novel = false)
        getNextIllustSeries(cursor)
    }
    verifySeriesId(page.illust_series_detail?.id, id)
    verifySeriesId(page.illust_series_first_illust?.series?.id, id)
    verifySeriesId(page.illust_series_latest_illust?.series?.id, id)
    val entries = page.items.distinctBy {
        requireNotNull(it)
        verifySeriesId(it.series?.id, id)
        require(it.id > 0)
        it.id
    }
    return page.copy(illusts = entries)
}
