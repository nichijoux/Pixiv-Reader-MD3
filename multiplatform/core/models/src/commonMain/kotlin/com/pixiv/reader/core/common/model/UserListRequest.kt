package com.pixiv.reader.core.common.model

import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.Query

enum class UserList(val feed: Feed, val personal: Boolean = false, val content: String = "") {
    ILLUSTRATIONS(Feed.USER_WORKS, content = "illust"),
    MANGA(Feed.USER_WORKS, content = "manga"),
    NOVELS(Feed.USER_NOVELS),
    NOVEL_SERIES(Feed.USER_NOVEL_SERIES),
    MANGA_SERIES(Feed.USER_MANGA_SERIES),
    RELATED(Feed.RELATED_USERS),
    FOLLOWING(Feed.FOLLOWING_USERS, personal = true),
    BOOKMARK_USERS(Feed.BOOKMARK_USERS),
    BOOKMARKS(Feed.BOOKMARKS, personal = true),
    BOOKMARK_NOVELS(Feed.BOOKMARK_NOVELS, personal = true),
}

fun Query.userRequest(viewer: Long): UserListRequest? {
    val list = if (feed == Feed.USER_WORKS && contentType == "manga") UserList.MANGA
        else UserList.entries.firstOrNull { it.feed == feed } ?: return null
    val target = if (id == 0L && list.personal) viewer else id
    return UserListRequest(list, target, viewer, privateOnly, text)
}

// 收藏者的目标是作品，不能因作品 ID 恰好等于当前 UID 而开启私密查询。
class UserListRequest(
    val list: UserList,
    val target: Long,
    viewer: Long,
    privateOnly: Boolean = false,
    tag: String? = null,
) {
    val canSelectVisibility = target > 0 && target == viewer && list.personal
    val restrict = if (canSelectVisibility && privateOnly) "private" else "public"
    val tag = tag?.takeIf { it.isNotBlank() && (list == UserList.BOOKMARKS || list == UserList.BOOKMARK_NOVELS) }

    fun query() = Query(list.feed, tag.orEmpty(), target, contentType = list.content, privateOnly = restrict == "private")
}
