package com.pixiv.reader.core.data

import com.pixiv.api.model.Profile
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.model.AuthorCounts
import com.pixiv.reader.core.common.model.AuthorInfo

fun User.authorInfo(profile: Profile? = null) = AuthorInfo(
    id, name, account, profile_image_urls?.best(), comment, profile?.let {
        AuthorCounts(it.total_illusts, it.total_manga, it.total_novels, it.total_bookmarks_public, it.total_follow_users)
    },
)
