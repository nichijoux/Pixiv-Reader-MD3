package com.pixiv.reader.feature.follow.data

import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.sortedUsers
import com.pixiv.reader.core.common.config.compareFollowNames

object FollowUserSorter {
    fun sort(users: List<UserPreview>, mode: FollowSortMode) = mode.sortedUsers(
        users,
        name = { it.user?.name.orEmpty() },
        latest = { it.illusts.orEmpty().firstOrNull()?.create_date },
        compareNames = ::compareFollowNames,
    )
}
