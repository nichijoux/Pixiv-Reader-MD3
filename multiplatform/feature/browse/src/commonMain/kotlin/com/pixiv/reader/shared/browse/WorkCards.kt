package com.pixiv.reader.shared.browse

import com.pixiv.reader.core.ui.component.actions.CreatorCard
import com.pixiv.reader.core.ui.component.actions.EntryCard
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.*
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.chooseCover
import com.pixiv.reader.core.ui.component.card.*
import com.pixiv.reader.core.ui.component.card.DownloadBadge
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Byline(creator: Creator, large: Boolean = false) {
    val app = LocalApp.current
    val modifier = Modifier.clip(AppShapes.pill).clickable(enabled = creator.id > 0) {
        app.navigate(Destination.Detail(Work(creator.id, Kind.USER, creator.name, creator, creator.avatar)))
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus)) {
        UserAvatar(creator.name, creator.avatar, Modifier.size(if (large) Sizes.s36 else Sizes.s20))
        Text(creator.name.ifBlank { stringResource(Res.string.unknown_user) },
            style = if (large) MaterialTheme.typography.titleSmall else MaterialTheme.typography.labelSmall,
            maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun DownloadWorkCard(
    entry: Download,
    status: DownloadBadge,
    formatBadge: (@Composable () -> Unit)?,
    onOpen: () -> Unit,
) {
    val app = LocalApp.current
    val prefs by app.library.preferences.collectAsState()
    FeedCard(
        entry.work, prefs, selected = false, toggle = null, open = { onOpen() }, localOnly = true,
        downloaded = entry.takeIf { it.state == "done" && it.key.format == "original" },
        downloadStatus = status, formatBadge = formatBadge,
    )
}

@Composable
internal fun FeedCard(
    work: Work,
    prefs: Preferences,
    selected: Boolean,
    toggle: (() -> Unit)?,
    open: (Work) -> Unit,
    modifier: Modifier = Modifier,
    stored: Boolean = false,
    localOnly: Boolean = false,
    rank: Int? = null,
    following: Boolean = false,
    downloaded: Download? = null,
    downloadStatus: DownloadBadge = DownloadBadge.None,
    formatBadge: (@Composable () -> Unit)? = null,
    favorite: ((Boolean) -> Unit)? = null,
) {
    val app = LocalApp.current
    val item = app.shown(work)
    val cards = LocalCards.current
    val author = item.creator
    val openAuthor = {
        if (author.id > 0) app.navigate(Destination.Detail(Work(author.id, Kind.USER, author.name, author, author.avatar)))
    }
    when {
        item.kind == Kind.USER -> cards.CreatorCard(
            remember(item, prefs) { item.creatorProfile { it.allowedBy(prefs) } }, { open(item) },
        )
        item.kind == Kind.SERIES -> SeriesCardLayout(
            resources = pixivCardResources, data = item.seriesCard(), formatCharacters = app.actions::novelCount,
            onClick = { open(item) }, onOpenAuthor = openAuthor,
        )
        item.isImage || item.isNovel -> cards.EntryCard(
            item, { item }, app, { open(item) }, app.actions::count, modifier, selected, toggle, favorite,
            unknown = if (stored) ({ app.bookmarkStored(item, app.library.preferences.value.privateFavorites) }) else null,
            onAuthor = openAuthor, rank = rank, following = following, localOnly = localOnly,
            blocked = item.blockKey in prefs.blockedWorks || localOnly && !item.allowedBy(prefs),
            coverUrl = LocalIllustDisplayConfig.current.thumbQuality.chooseCover(item.cover, item.pages.firstOrNull()),
            download = downloadStatus, badge = formatBadge, context = { contextMenu(true, it) },
            cover = if (downloaded == null) null else { image ->
                // 缺页也保留本地封面槽，避免回退到远端封面或向加载器提交无效下标。
                val page = remember(downloaded) {
                    downloaded.imagePages().slot(0)?.let { DownloadPage(downloaded.key, it, downloaded.owner) }
                }
                PixivImage(null, image, item.title, downloaded = page)
            },
        )
        else -> RowCard(item, selected, open)
    }
}

@Composable
internal fun BadgeText(value: String, color: Color = Color.Black.copy(alpha = 0.62f)) {
    Text(value, Modifier.background(color, AppShapes.small).padding(horizontal = Spacing.sm, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1)
}

@Composable
private fun RowCard(work: Work, selected: Boolean, open: (Work) -> Unit) {
    val app = LocalApp.current
    val scheme = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier.fillMaxWidth().pressScale(interactions),
        onClick = { open(work) }, interactionSource = interactions,
        shape = AppShapes.large, color = if (selected) scheme.secondaryContainer else scheme.surfaceContainerLow,
    ) {
        Row(Modifier.padding(Spacing.mdPlus).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (!work.cover.isNullOrBlank()) {
                PixivImage(work.cover, Modifier.width(104.dp).aspectRatio(1f).clip(AppShapes.card),
                    work.title)
                Spacer(Modifier.width(Spacing.mdPlus))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus)) {
                if (!work.seriesTitle.isNullOrBlank()) {
                    Text(work.seriesTitle.orEmpty(), style = MaterialTheme.typography.labelMedium,
                        color = scheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(work.title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Byline(work.creator)
                if (work.caption.isNotBlank()) Text(work.caption, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
                if (work.tags.isNotEmpty()) Text(work.tags.joinToString("  ") { "#$it" },
                    color = scheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.labelSmall)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                    if (work.adult) BadgeText("R-18", scheme.error)
                    if (work.ai) BadgeText("AI")
                    if (work.favorites > 0) {
                        Icon(Icons.Filled.Favorite, null, Modifier.size(Sizes.s16), tint = scheme.outline)
                        Text(app.actions.count(work.favorites), style = MaterialTheme.typography.labelMedium)
                    }
                    if (work.wordCount > 0) Text(app.actions.count(work.wordCount), style = MaterialTheme.typography.labelMedium)
                    Text(work.date.take(10), maxLines = 1, color = scheme.outline, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
