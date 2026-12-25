package com.pixiv.reader.core.ui.component.card

import androidx.compose.runtime.Composable
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.model.avatar
import com.pixiv.reader.core.common.model.previewIllusts
import com.pixiv.reader.core.common.model.squareCover
import com.pixiv.reader.core.ui.component.actions.LocalCardActionsHost
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter
import com.pixiv.reader.core.ui.component.actions.accepts

@Composable
fun UserPreview.toCreatorProfile(): CreatorProfile {
    val filter = LocalContentFilter.current
    val blocks = LocalCardActionsHost.current?.blockRules
    return CreatorProfile(
        id = user?.id ?: 0L,
        name = user?.name.orEmpty(),
        avatarUrl = user?.profile_image_urls?.avatar(),
        covers = previewIllusts().mapNotNull {
            if (filter.accepts(it) && blocks?.blocks(it) != true) it.image_urls?.squareCover() else null
        },
        isFollowed = user?.is_followed == true,
    )
}
