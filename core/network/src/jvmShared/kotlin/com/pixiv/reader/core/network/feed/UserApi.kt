package com.pixiv.reader.core.network.feed

import com.pixiv.reader.core.common.model.userRequest
import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.network.model.creator
import com.pixiv.reader.core.network.model.creatorWork
import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.network.model.plainText
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.Kind
import com.pixiv.api.Pageable
import com.pixiv.api.model.UserPreview
import com.pixiv.api.model.UserResponse
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserListRequest

suspend fun AppApi.userProfile(id: Long): UserResponse {
    require(id > 0)
    val result = getUserDetail(id)
    val author = result.user
    return if (author == null || author.id != id || author.is_access_blocking_user == true) {
        UserResponse()
    } else result
}

// 续页只接受该列表的游标。沿用服务器的编码及偏移，但不允许改变目标、类型或权限。
private fun UserListRequest.verify(cursor: String?) {
    require(target > 0)
    if (cursor == null) return
    val url = pageAddress(cursor)
    val path = when (list) {
        UserList.ILLUSTRATIONS, UserList.MANGA -> "user/illusts"
        UserList.NOVELS -> "user/novels"
        UserList.NOVEL_SERIES -> "user/novel-series"
        UserList.MANGA_SERIES -> "user/illust-series"
        UserList.RELATED -> "user/related"
        UserList.BOOKMARK_USERS -> "illust/bookmark/users"
        UserList.FOLLOWING -> "user/following"
        UserList.BOOKMARKS -> "user/bookmarks/illust"
        UserList.BOOKMARK_NOVELS -> "user/bookmarks/novel"
    }
    require(url.encodedPath == "/v1/$path")
    val id = when (list) {
        UserList.BOOKMARK_USERS -> "illust_id"
        UserList.RELATED -> "seed_user_id"
        else -> "user_id"
    }
    require(url.queryParameterValues(id).all { it?.toLongOrNull() == target })
    require(url.queryParameterValues("restrict").all { it == restrict })
    require(url.queryParameterValues("tag").all { it.orEmpty() == tag.orEmpty() })
    if (list == UserList.ILLUSTRATIONS || list == UserList.MANGA) {
        require(url.queryParameterValues("type").all { it == artworkType })
    }
}

private val UserListRequest.artworkType get() = if (list == UserList.MANGA) "manga" else "illust"

suspend fun AppApi.userArtwork(request: UserListRequest, cursor: String? = null) = with(request) {
    require(list == UserList.ILLUSTRATIONS || list == UserList.MANGA || list == UserList.BOOKMARKS)
    verify(cursor)
    val result = when {
        cursor != null -> getNextIllusts(cursor)
        list == UserList.BOOKMARKS -> getUserBookmarkedIllusts(target, restrict, tag)
        else -> getUserIllusts(target, artworkType)
    }
    result.projectItems { item ->
        item.takeIf { it.id > 0 && (list == UserList.BOOKMARKS || it.user?.id == target) }
    }
}

suspend fun AppApi.userBooks(request: UserListRequest, cursor: String? = null) = with(request) {
    require(list == UserList.NOVELS || list == UserList.BOOKMARK_NOVELS)
    verify(cursor)
    val result = when {
        cursor != null -> getNextNovels(cursor)
        list == UserList.BOOKMARK_NOVELS -> getUserBookmarkedNovels(target, restrict, tag)
        else -> getUserNovels(target)
    }
    result.projectItems { item ->
        item.takeIf { it.id > 0 && (list == UserList.BOOKMARK_NOVELS || it.user?.id == target) }
    }
}

internal fun Pageable<UserPreview>.visibleUsers() = projectItems { item ->
    item.takeIf { (it.user?.id ?: 0L) > 0L && it.is_muted != true }
}

suspend fun AppApi.userPeople(request: UserListRequest, cursor: String? = null) = with(request) {
    require(list == UserList.BOOKMARK_USERS || list == UserList.RELATED || list == UserList.FOLLOWING)
    verify(cursor)
    val result = when {
        cursor != null -> getNextUsers(cursor)
        list == UserList.RELATED -> getRelatedUsers(target)
        list == UserList.BOOKMARK_USERS -> getIllustBookmarkUsers(target)
        else -> getFollowingUsers(target, restrict)
    }
    result.visibleUsers()
}

suspend fun AppApi.userNovelSeries(request: UserListRequest, cursor: String? = null) = with(request) {
    require(list == UserList.NOVEL_SERIES)
    verify(cursor)
    val result = if (cursor == null) getUserNovelSeries(target) else getNextNovelSeries(cursor)
    result.projectItems { item -> item.takeIf { it.id > 0 && (it.user == null || it.user?.id == target) } }
}

suspend fun AppApi.userMangaSeries(request: UserListRequest, cursor: String? = null) = with(request) {
    require(list == UserList.MANGA_SERIES)
    verify(cursor)
    val result = if (cursor == null) getUserIllustSeries(target) else getNextMangaSeries(cursor)
    result.projectItems { item -> item.takeIf { it.id > 0 && (it.user == null || it.user?.id == target) } }
}

internal fun <R : Any, T : Any> Pageable<R>.rowBatch(transform: (R) -> T?): PageBatch<T> {
    // Gson 允许列表中出现 null，包括老版本缓存。
    val rows: List<R?> = items.orEmpty()
    return PageBatch(rows.mapNotNull { it?.let(transform) }, nextPageUrl?.takeIf(String::isNotBlank))
}

/** 保留插画源对象供原生下载和历史快照按需读取。网页和隐私游标仍先经过各自列表校验。 */
suspend fun <T : Any> AppApi.userEntries(
    request: UserListRequest,
    cursor: String?,
    row: (Work, Illust?) -> T,
): PageBatch<T> {
    return when (request.list) {
        UserList.ILLUSTRATIONS, UserList.MANGA, UserList.BOOKMARKS ->
            userArtwork(request, cursor).rowBatch { row(it.work(), it) }
        UserList.NOVELS, UserList.BOOKMARK_NOVELS -> userBooks(request, cursor).rowBatch { row(it.work(), null) }
        UserList.BOOKMARK_USERS, UserList.FOLLOWING, UserList.RELATED ->
            userPeople(request, cursor).rowBatch { it.creatorWork()?.let { creator -> row(creator, null) } }
        UserList.NOVEL_SERIES -> userNovelSeries(request, cursor).rowBatch {
            row(Work(it.id, Kind.SERIES, it.title.orEmpty(), it.user.creator(),
                caption = it.caption.plainText(), pageCount = it.content_count, novelSeries = true,
                wordCount = it.total_character_count, concluded = it.is_concluded, bookmarked = it.watchlist_added), null)
        }
        UserList.MANGA_SERIES -> userMangaSeries(request, cursor).rowBatch {
            row(Work(it.id, Kind.SERIES, it.title.orEmpty(), it.user.creator(),
                it.cover_image_urls?.best() ?: it.cover_image_urls?.square_medium,
                caption = it.caption.plainText(), pageCount = it.series_work_count, date = it.create_date.orEmpty()), null)
        }
    }
}

suspend fun <T : Any> AppApi.followingEntries(
    query: Query,
    owner: Long,
    cursor: String?,
    row: (Work, Illust?) -> T,
): PageBatch<T> {
    query.userRequest(owner)?.let { return userEntries(it, cursor, row) }
    return when (query.feed) {
        Feed.FOLLOWING -> homePage(HomeFeed.FOLLOW, cursor).rowBatch { row(it.work(), it) }
        Feed.NOVEL_FOLLOWING -> novelPage(NovelChannel.FOLLOW, cursor, includePrivate = query.target.isEmpty())
            .rowBatch { row(it.work(), null) }
        else -> error("Unsupported timeline")
    }
}
