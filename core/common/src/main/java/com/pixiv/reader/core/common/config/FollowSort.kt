package com.pixiv.reader.core.common.config

/** 只对已加载的关注者排序。关注时间保留接口顺序，空名和无代表作排最后。 */
fun <T> FollowSortMode.sortedUsers(
    users: List<T>,
    name: (T) -> String,
    latest: (T) -> String?,
    compareNames: (String, String) -> Int,
): List<T> = when (this) {
    FollowSortMode.FOLLOW_TIME -> users
    FollowSortMode.LATEST_WORK -> users.sortedByDescending { latest(it).orEmpty() }
    FollowSortMode.NAME_ASC, FollowSortMode.NAME_DESC -> users.sortedWith { a, b ->
        val na = name(a)
        val nb = name(b)
        when {
            na.isBlank() && nb.isBlank() -> 0
            na.isBlank() -> 1
            nb.isBlank() -> -1
            this == FollowSortMode.NAME_DESC -> compareNames(nb, na)
            else -> compareNames(na, nb)
        }
    }
}
