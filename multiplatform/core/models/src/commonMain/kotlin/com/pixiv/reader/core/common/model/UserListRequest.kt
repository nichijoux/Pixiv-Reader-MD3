package com.pixiv.reader.core.common.model

enum class UserList {
    ILLUSTRATIONS, MANGA, NOVELS, NOVEL_SERIES, MANGA_SERIES,
    RELATED, FOLLOWING, BOOKMARK_USERS, BOOKMARKS, BOOKMARK_NOVELS,
}

// 收藏者的目标是作品，不能因作品 ID 恰好等于当前 UID 而开启私密查询。
class UserListRequest(
    val list: UserList,
    val target: Long,
    viewer: Long,
    privateOnly: Boolean = false,
    tag: String? = null,
) {
    val canSelectVisibility = target > 0 && target == viewer &&
        (list == UserList.FOLLOWING || list == UserList.BOOKMARKS || list == UserList.BOOKMARK_NOVELS)
    val restrict = if (canSelectVisibility && privateOnly) "private" else "public"
    val tag = tag?.takeIf { it.isNotBlank() && (list == UserList.BOOKMARKS || list == UserList.BOOKMARK_NOVELS) }
}
