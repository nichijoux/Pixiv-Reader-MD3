package com.pixiv.reader.core.ui.component.card

import com.pixiv.reader.core.common.model.avatar
import com.pixiv.api.model.User

fun ProfileHeaderData(user: User?): ProfileHeaderData = ProfileHeaderData(
    name = user?.name.orEmpty(),
    account = user?.account,
    avatarUrl = user?.profile_image_urls?.avatar(),
)
