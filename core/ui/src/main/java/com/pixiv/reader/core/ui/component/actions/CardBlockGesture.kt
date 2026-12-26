package com.pixiv.reader.core.ui.component.actions

import com.pixiv.reader.core.ui.component.card.CardControls
import com.pixiv.reader.core.ui.component.card.rememberCardControls
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import com.pixiv.reader.core.ui.component.detail.HeroSeedStore
import com.pixiv.reader.core.ui.component.detail.LocalHeroMorphEnabled
import com.pixiv.reader.core.ui.component.detail.illustCoverKey
import com.pixiv.reader.core.ui.component.detail.novelCoverKey
import com.google.gson.Gson
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalResources
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.ui.R

internal fun CardBlockRules.blocks(illust: Illust): Boolean =
    blocks<com.pixiv.api.model.Tag?>("illust", illust.id, illust.user?.id, illust.is_muted == true, illust.tags.orEmpty()) {
        it?.name?.takeIf(String::isNotBlank) ?: it?.translated_name
    }

private val payloadGson = Gson()

@Composable
internal fun androidCardControls(
    targetId: Long,
    title: String?,
    coverUrl: String?,
    authorId: Long?,
    authorName: String?,
    tags: List<String>,
    serverMuted: Boolean,
    favorite: Boolean,
    localOnly: Boolean,
    payload: () -> Any,
    onClick: () -> Unit,
    onToggle: ((Boolean) -> Unit)?,
    onUnknown: (() -> Unit)?,
    illust: Illust? = null,
    aspectRatio: Float? = 3f / 4f,
    preview: Boolean = true,
): CardControls {
    val novel = illust == null
    val type = if (novel) "novel" else "illust"
    val favorites = LocalFavoriteState.current
    val overrides = if (novel) favorites?.novelBookmarks else favorites?.illustBookmarks
    val confirmed by remember(overrides, targetId) { derivedStateOf { overrides?.value?.get(targetId) } }
    val controller = LocalCardActionsHost.current
    val resources = LocalResources.current
    val hero = LocalHeroMorphEnabled.current
    val blocked by remember(controller, type, targetId, authorId, serverMuted, tags) {
        derivedStateOf {
            val rules = controller?.blockRules ?: CardBlockRules.Empty
            rules.blocks(type, targetId, authorId, serverMuted, tags) { it }
        }
    }
    return rememberCardControls(
        key = "$type:$targetId", blocked = blocked, initial = favorite, confirmed = confirmed,
        onClick = {
            if (preview) HeroSeedStore.seed(
                if (novel) novelCoverKey(targetId) else illustCoverKey(targetId),
                HeroSeed(coverUrl.orEmpty(), aspectRatio, title, authorName), activateHero = hero,
            )
            onClick()
        },
        onBlocked = { controller?.showMessage(resources.getString(R.string.card_msg_blocked_no_detail)) },
        onMenu = controller?.let { host ->
            { checked ->
                host.show(CardActionTarget(
                    targetType = type, targetId = targetId, title = title, coverUrl = coverUrl,
                    authorId = authorId, authorName = authorName, tags = tags, illust = illust,
                    payloadProvider = { payloadGson.toJson(payload()) }, isBookmarked = checked, localOnly = localOnly,
                ))
            }
        },
        onToggle = onToggle?.takeUnless { localOnly || targetId <= 0L },
        onEdit = controller?.let { host -> { checked -> host.openQuickBookmark(type, targetId, checked) } },
        onUnknown = onUnknown, localFeedback = favorites == null && LocalFavoriteActions.current == null,
    )
}
