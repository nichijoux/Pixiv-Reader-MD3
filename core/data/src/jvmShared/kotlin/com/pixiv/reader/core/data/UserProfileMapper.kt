package com.pixiv.reader.core.data

import com.pixiv.api.model.UserResponse
import com.pixiv.reader.shared.MutedHistory
import com.pixiv.reader.core.network.model.work
import com.pixiv.api.model.Profile
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.model.AuthorCounts
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.avatar

fun User.authorInfo(profile: Profile? = null) = AuthorInfo(
    id, name, account, profile_image_urls?.avatar(), comment, profile?.let {
        AuthorCounts(it.total_illusts, it.total_manga, it.total_novels, it.total_bookmarks_public, it.total_follow_users)
    },
)

fun UserResponse.profileWork() = user?.let { it.work().copy(authorInfo = it.authorInfo(profile)) }

fun com.pixiv.api.model.MutedHistory.muteList() = MutedHistory(
    mute_users.orEmpty().filterNotNull().map { it.user?.authorInfo() },
    mute_tags.orEmpty().filterNotNull().map { it.translated_name ?: it.tag_name.orEmpty() },
)
