package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.fillMaxWidth
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.ui.component.card.IllustCard
import com.pixiv.reader.core.ui.component.grid.fallbackCoverHeight
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

@Composable
internal fun UserArtwork(
    item: UserEntry,
    visible: List<UserEntry>,
    onOpenIllust: (Long) -> Unit,
    onOpenUser: (Long) -> Unit,
    onToggleFavorite: ((Long, Boolean) -> Unit)? = null,
) {
    val image = item.image ?: return
    IllustCard(
        image, { onOpenIllust(image.id) }, Modifier.fillMaxWidth(), fallbackCoverHeight(image.id),
        onToggleFavorite = onToggleFavorite?.let { toggle -> { fav -> toggle(image.id, fav) } },
        onOpenAuthor = { image.user?.id?.let(onOpenUser) },
        browseItems = { visible.mapNotNull(UserEntry::image) },
    )
}
