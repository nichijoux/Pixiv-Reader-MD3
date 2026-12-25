package com.pixiv.reader.core.network.feed

import com.pixiv.api.model.UserResponse
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserListRequest
import okhttp3.HttpUrl.Companion.toHttpUrl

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
    val url = cursor.toHttpUrl()
    require(url.isHttps && url.host == "app-api.pixiv.net" && url.port == 443 &&
        url.username.isEmpty() && url.password.isEmpty() && url.fragment == null)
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

suspend fun AppApi.userPeople(request: UserListRequest, cursor: String? = null) = with(request) {
    require(list == UserList.BOOKMARK_USERS || list == UserList.RELATED || list == UserList.FOLLOWING)
    verify(cursor)
    val result = when {
        cursor != null -> getNextUsers(cursor)
        list == UserList.RELATED -> getRelatedUsers(target)
        list == UserList.BOOKMARK_USERS -> getIllustBookmarkUsers(target)
        else -> getFollowingUsers(target, restrict)
    }
    result.projectItems { item -> item.takeIf { (it.user?.id ?: 0) > 0 && it.is_muted != true } }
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
