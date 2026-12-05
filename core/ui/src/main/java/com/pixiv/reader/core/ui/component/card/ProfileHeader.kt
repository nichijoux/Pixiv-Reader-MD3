package com.pixiv.reader.core.ui.component.card

import com.pixiv.api.model.User

data class ProfileHeaderData(
    val name: String,
    val account: String? = null,
    val avatarUrl: String? = null,
)

fun ProfileHeaderData(user: User?): ProfileHeaderData = ProfileHeaderData(
    name = user?.name.orEmpty(),
    account = user?.account,
    avatarUrl = user?.profile_image_urls?.best(),
)
