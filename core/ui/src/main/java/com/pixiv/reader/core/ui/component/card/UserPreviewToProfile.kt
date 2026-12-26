package com.pixiv.reader.core.ui.component.card

import com.pixiv.reader.shared.PageActions
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.network.model.cardWork
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.ui.component.actions.EntryCard
import com.pixiv.reader.core.ui.component.actions.CreatorCard
import com.pixiv.reader.core.ui.component.actions.cardPayload
import com.pixiv.reader.core.ui.component.actions.CardBlockRules
import com.pixiv.reader.core.ui.component.detail.IllustBrowseSessionStore
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.network.model.creatorWork
import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import com.pixiv.reader.core.ui.component.actions.blocks
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.ui.component.actions.LocalCardActionsHost
import com.pixiv.reader.core.ui.component.actions.LocalContentFilter

@Composable
fun UserPreview.toCreatorProfile(): CreatorProfile {
    val work = remember(this) { creatorWork() } ?: return CreatorProfile(0, "", null)
    return work.toCreatorProfile()
}

@Composable
fun Work.toCreatorProfile(): CreatorProfile {
    val filter = LocalContentFilter.current
    val blocks = LocalCardActionsHost.current?.blockRules
    return remember(this, filter, blocks) {
        creatorProfile { item ->
            filter.acceptsWork(item.adult, item.ai) &&
                blocks?.blocks("illust", item.id, item.creator.id, item.muted, item.tags) { it } != true
        }
    }
}

@Composable
fun UserEntryCard(
    entry: UserEntry,
    visible: List<UserEntry>,
    pages: PageActions,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    select: (() -> Unit)? = null,
    favorite: ((Boolean) -> Unit)? = null,
    allowFavorite: Boolean = true,
    tag: ((String) -> Unit)? = null,
    following: Boolean = false,
    unknown: (() -> Unit)? = null,
    series: (Long) -> Unit = pages::openSeries,
) {
    val host = LocalCardActionsHost.current
    if (!entry.work.isNovel && !entry.work.isImage) {
        host.CreatorCard(entry.work.toCreatorProfile(), onClick, modifier)
        return
    }
    val quality = LocalIllustDisplayConfig.current.thumbQuality
    val card = remember(entry, quality) { entry.image?.cardWork(quality) ?: entry.work }
    val locale = LocalLocale.current.platformLocale
    host.EntryCard(
        card, entry::cardPayload, pages,
        onClick = {
            if (entry.image != null) {
                IllustBrowseSessionStore.publish(
                    visible.mapNotNull(UserEntry::image), card.id, host?.blockRules ?: CardBlockRules.Empty,
                )
            }
            onClick()
        },
        formatCount = { if (card.isNovel) formatCountForNovel(it) else formatCount(it.toLong(), locale) },
        modifier = modifier, selected = selected, select = select, favorite = favorite,
        allowFavorite = allowFavorite, unknown = unknown, onTag = tag, onSeries = series, following = following,
    )
}
