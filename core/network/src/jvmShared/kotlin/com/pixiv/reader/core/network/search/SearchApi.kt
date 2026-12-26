package com.pixiv.reader.core.network.search

import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.network.feed.rowBatch
import com.pixiv.reader.core.network.model.creatorWork
import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.Work
import com.pixiv.api.model.IllustResponse
import com.pixiv.api.model.NovelResponse
import com.pixiv.api.network.AppApi
import com.pixiv.reader.shared.SearchGenreOption
import com.pixiv.reader.shared.SearchLangOption
import com.pixiv.reader.shared.SearchOptions
import com.pixiv.reader.core.network.feed.pageFor
import com.pixiv.reader.core.network.feed.visibleUsers
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchMode
import com.pixiv.reader.feature.discover.state.SearchRequest
import com.pixiv.reader.feature.discover.state.bodyRange
import com.pixiv.reader.feature.discover.state.matchesClientFilter
import com.pixiv.reader.feature.discover.state.needsClientFilter
import com.pixiv.reader.feature.discover.state.resolutionRange

suspend fun <T : Any> AppApi.searchEntries(
    query: Query,
    cursor: String?,
    row: (Work, Illust?, Boolean?) -> T,
): PageBatch<T> = when (query.feed) {
    Feed.SEARCH -> fetchIllustPage(requireNotNull(query.request), cursor).rowBatch {
        if (it.id > 0) row(it.work(), it, it.is_bookmarked) else null
    }
    Feed.SEARCH_NOVELS -> fetchNovelPage(requireNotNull(query.request), cursor).rowBatch {
        if (it.id > 0) row(it.work(), null, it.is_bookmarked) else null
    }
    Feed.SEARCH_USERS -> fetchUserPage(query.text, cursor).rowBatch {
        it.creatorWork()?.let { author -> row(author, null, null) }
    }
    else -> error("Invalid search feed")
}

suspend fun AppApi.searchChoices(): SearchOptions {
    val data = searchOptions(word = "")
    return SearchOptions(
        tools = data.illust?.tool?.options.orEmpty(),
        genres = data.novel?.genre?.options.orEmpty().map { SearchGenreOption(it.id, it.label) },
        languages = data.novel?.lang?.options.orEmpty().map { SearchLangOption(it.code, it.name) },
    )
}

suspend fun AppApi.fetchUserPage(word: String, cursor: String? = null) = word.trim().let { term ->
    require(term.isNotEmpty())
    val page = if (cursor == null) searchUsers(term) else getNextUsers(cursor.pageFor("/v1/search/user", "word" to term))
    page.visibleUsers()
}

suspend fun AppApi.suggestTagNames(word: String) = searchAutocomplete(word).tags.orEmpty().asSequence()
    .filterNotNull().mapNotNull { it.name?.trim()?.takeIf(String::isNotEmpty) }.distinct().take(8).toList()

// 续页沿用服务端完整 URL，客户端筛选仍以发起本轮搜索时的条件为准。
suspend fun AppApi.fetchIllustPage(plan: SearchRequest, cursor: String? = null): IllustResponse {
    val f = plan.effectiveFilters
    if (cursor != null) return getNextIllusts(cursor).filteredBy(f)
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
                .filter { f.matchesClientFilter(it.isAi(), it.isR18()) }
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

suspend fun AppApi.fetchNovelPage(plan: SearchRequest, cursor: String? = null): NovelResponse {
    val f = plan.effectiveFilters
    if (cursor != null) return getNextNovels(cursor).filteredBy(f)
    if (plan.mode == SearchMode.POPULAR_PREVIEW) {
        val resp = popularNovelPreview(
            word = plan.requestWord,
            searchTarget = plan.searchTarget,
            startDate = plan.startDate,
            endDate = plan.endDate,
        )
        return resp.copy(
            novels = resp.novels.take(10)
                .filter { f.matchesClientFilter(it.isAi(), it.isR18()) }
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

private fun IllustResponse.filteredBy(f: SearchFilters): IllustResponse =
    if (!f.needsClientFilter()) this
    else copy(illusts = illusts.filter { f.matchesClientFilter(it.isAi(), it.isR18()) })

private fun NovelResponse.filteredBy(f: SearchFilters): NovelResponse =
    if (!f.needsClientFilter()) this
    else copy(novels = novels.filter { f.matchesClientFilter(it.isAi(), it.isR18()) })
