package com.pixiv.reader.core.ui.component.actions

import com.pixiv.reader.shared.novelCard
import com.pixiv.reader.shared.Work
import com.google.gson.Gson
import com.pixiv.api.model.Illust

internal fun CardBlockRules.blocks(illust: Illust): Boolean =
    blocks<com.pixiv.api.model.Tag?>("illust", illust.id, illust.user?.id, illust.is_muted == true, illust.tags.orEmpty()) {
        it?.name?.takeIf(String::isNotBlank) ?: it?.translated_name
    }

private val payloadGson = Gson()

internal fun Work.cardPayload(image: Illust?) = CardPayload(image) {
    payloadGson.toJson(image?.copy(is_bookmarked = null) ?: novelCard().copy(isFavorite = false))
}
