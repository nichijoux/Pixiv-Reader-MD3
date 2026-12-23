package com.pixiv.reader.feature.discover.state

import com.pixiv.api.model.IllustResponse
import com.pixiv.api.model.NovelResponse
import com.pixiv.api.network.AppApi

internal suspend fun AppApi.fetchIllustPage(plan: SearchRequest): IllustResponse {
    val f = plan.effectiveFilters
    if (plan.mode == SearchMode.POPULAR_PREVIEW) {
        val resp = popularPreview(
            word = plan.requestWord,
            searchTarget = plan.searchTarget,
            startDate = plan.startDate,
            endDate = plan.endDate,
            bookmarkNumMin = f.bookmarkNumMin,
            tool = f.tool,
            lang = f.lang,
            searchAiType = plan.searchAiType,
            ratioPattern = f.ratioPattern,
        )
        return resp.copy(
            illusts = resp.illusts.take(10)
                .filter { matchesClientFilter(it.illust_ai_type, it.x_restrict, f) }
                .distinctBy { it.id },
            next_url = null,
        )
    }
    val res = resolutionRange(f.resolutionBucket)
    val resp = searchIllusts(
        word = plan.requestWord,
        sort = plan.effectiveSort,
        searchTarget = plan.searchTarget,
        startDate = plan.startDate,
        endDate = plan.endDate,
        bookmarkNumMin = f.bookmarkNumMin,
        tool = f.tool,
        lang = f.lang,
        searchAiType = plan.searchAiType,
        ratioPattern = f.ratioPattern,
        contentType = f.contentType,
        widthMin = res?.widthMin,
        widthMax = res?.widthMax,
        heightMin = res?.heightMin,
        heightMax = res?.heightMax,
    )
    return resp.filteredBy(f)
}

internal suspend fun AppApi.fetchNovelPage(plan: SearchRequest): NovelResponse {
    val f = plan.effectiveFilters
    if (plan.mode == SearchMode.POPULAR_PREVIEW) {
        val resp = popularNovelPreview(
            word = plan.requestWord,
            searchTarget = plan.searchTarget,
            startDate = plan.startDate,
            endDate = plan.endDate,
        )
        return resp.copy(
            novels = resp.novels.take(10)
                .filter { matchesClientFilter(it.novel_ai_type, it.x_restrict, f) }
                .distinctBy { it.id },
            next_url = null,
        )
    }
    val body = bodyRange(f)
    val resp = searchNovels(
        word = plan.requestWord,
        sort = plan.effectiveSort,
        searchTarget = plan.searchTarget,
        startDate = plan.startDate,
        endDate = plan.endDate,
        bookmarkNumMin = f.bookmarkNumMin,
        genre = f.genre,
        lang = f.lang,
        searchAiType = plan.searchAiType,
        isOriginalOnly = f.isOriginalOnly,
        isReplaceableOnly = f.isReplaceableOnly,
        textLengthMin = body.textMin,
        textLengthMax = body.textMax,
        wordCountMin = body.wordMin,
        wordCountMax = body.wordMax,
        readingTimeMin = body.readMin,
        readingTimeMax = body.readMax,
    )
    return resp.filteredBy(f)
}

internal fun IllustResponse.filteredBy(f: SearchFilters): IllustResponse =
    if (!f.needsClientFilter()) this
    else copy(illusts = illusts.filter { matchesClientFilter(it.illust_ai_type, it.x_restrict, f) })

internal fun NovelResponse.filteredBy(f: SearchFilters): NovelResponse =
    if (!f.needsClientFilter()) this
    else copy(novels = novels.filter { matchesClientFilter(it.novel_ai_type, it.x_restrict, f) })
