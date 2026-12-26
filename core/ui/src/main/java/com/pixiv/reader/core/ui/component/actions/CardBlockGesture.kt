package com.pixiv.reader.core.ui.component.actions

import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.shared.novelCard
import com.pixiv.reader.core.ui.component.card.CardControls
import com.pixiv.reader.shared.Work
import com.google.gson.Gson
import androidx.compose.runtime.Composable
import com.pixiv.api.model.Illust

internal fun CardBlockRules.blocks(illust: Illust): Boolean =
    blocks<com.pixiv.api.model.Tag?>("illust", illust.id, illust.user?.id, illust.is_muted == true, illust.tags.orEmpty()) {
        it?.name?.takeIf(String::isNotBlank) ?: it?.translated_name
    }

private val payloadGson = Gson()

internal fun UserEntry.cardPayload() = CardPayload(image) {
    payloadGson.toJson(image?.copy(is_bookmarked = null) ?: work.novelCard().copy(isFavorite = false))
}

@Composable
internal fun androidCardControls(
    work: Work,
    localOnly: Boolean,
    payload: () -> Any,
    onClick: () -> Unit,
    onToggle: ((Boolean) -> Unit)?,
    onUnknown: (() -> Unit)?,
    illust: Illust? = null,
    preview: Boolean = true,
): CardControls {
    return LocalCardActionsHost.current.controls(
        work, payload = { CardPayload(illust) { payloadGson.toJson(payload()) } },
        onClick = onClick, onToggle = onToggle, onUnknown = onUnknown,
        allowFavorite = onToggle != null, localOnly = localOnly, preview = preview,
    )
}
