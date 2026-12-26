package com.pixiv.reader.shared.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import com.pixiv.reader.core.common.model.TagType
import com.pixiv.reader.core.ui.component.card.*
import com.pixiv.reader.core.ui.component.card.DownloadBadge
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.grid.fallbackCoverHeight
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun Byline(creator: Creator, large: Boolean = false, enabled: Boolean = true) {
    val app = LocalApp.current
    val modifier = Modifier.clip(AppShapes.pill).clickable(enabled = enabled && creator.id > 0) {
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
    val menu = remember { WorkMenu(localOnly = true) }
    WorkMenuHost(menu)
    WorkCard(
        seed = entry.work,
        menu = menu,
        compact = prefs.compact,
        blocked = entry.work.blockKey in prefs.blockedWorks || !entry.work.allowedBy(prefs),
        selected = false,
        selecting = false,
        rank = null,
        following = false,
        open = { onOpen() },
        downloaded = entry.takeIf { it.state == "done" && it.key.format == "original" },
        downloadStatus = status,
        formatBadge = formatBadge,
    )
}

@Composable
internal fun FeedCard(
    work: Work,
    menu: WorkMenu,
    prefs: Preferences,
    selected: Boolean,
    toggle: (() -> Unit)?,
    open: (Work) -> Unit,
    modifier: Modifier = Modifier,
) {
    val click: (Work) -> Unit = if (toggle == null) open else ({ toggle() })
    if (work.isImage || work.isNovel) {
        WorkCard(work, menu, prefs.compact, work.blockKey in prefs.blockedWorks, selected, toggle != null,
            null, false, click, modifier = modifier)
    } else RowCard(work, selected, toggle != null, click)
}

@Composable
internal fun WorkCard(
    seed: Work,
    menu: WorkMenu,
    compact: Boolean,
    blocked: Boolean,
    selected: Boolean,
    selecting: Boolean,
    rank: Int?,
    following: Boolean,
    open: (Work) -> Unit,
    modifier: Modifier = Modifier,
    downloaded: Download? = null,
    downloadStatus: DownloadBadge = DownloadBadge.None,
    formatBadge: (@Composable () -> Unit)? = null,
    onFavorite: ((Boolean) -> Unit)? = null,
) {
    val app = LocalApp.current
    val work = app.shown(seed)
    val actions = app.menuActions(work, menu.localOnly)
    val showMenu = { if (actions != null) menu.actions = work }
    val controls = rememberCardControls(
        key = work.blockKey, blocked = blocked, initial = work.bookmarked,
        confirmed = work.bookmarked.takeIf { !menu.stored || app.knownBookmark(work) },
        onClick = { open(work) }, onBlocked = { app.message(Res.string.card_msg_blocked_no_detail) },
        onMenu = if (actions == null) null else ({ showMenu() }),
        onToggle = if (actions?.canBookmark != true) null else onFavorite ?: ({ checked ->
            app.bookmark(work, checked, app.library.preferences.value.privateFavorites)
        }),
        onUnknown = if (menu.stored) ({ app.bookmarkStored(work, app.library.preferences.value.privateFavorites) }) else null,
        onEdit = { menu.bookmark = work }, enabled = !app.busy(work),
    )
    val author = work.creator
    val openAuthor = {
        if (author.id > 0) app.navigate(Destination.Detail(Work(author.id, Kind.USER, author.name, author, author.avatar)))
    }
    val search = { tag: String ->
        val type = if (work.isNovel) TagType.NOVEL else TagType.ILLUST
        app.navigate(Destination.Listing(Query(type.search.feed, tag)))
    }
    val gestures = modifier.contextMenu(!selecting && actions != null, showMenu)
    if (work.isImage) {
        ArtworkCard(
            work = work, controls = controls, onOpenAuthor = openAuthor, onTagClick = search,
            formatCount = app.actions::count, compact = compact, coverHeight = fallbackCoverHeight(work.id),
            modifier = gestures.fillMaxWidth(), rank = rank,
            selectionMode = selecting, selected = selected, onToggleSelect = { open(work) },
            coverUrl = LocalIllustDisplayConfig.current.thumbQuality.chooseCover(work.cover, work.pages.firstOrNull()),
            download = downloadStatus,
            cover = if (downloaded == null) null else { image ->
                // 缺页也保留本地封面槽，避免回退到远端封面或向加载器提交无效下标。
                val page = remember(downloaded) {
                    downloaded.imagePages().slot(0)?.let { DownloadPage(downloaded.key, it, downloaded.owner) }
                }
                PixivImage(null, image, work.title, downloaded = page)
            },
        )
    } else {
        NovelCardContent(
            novel = remember(work) { work.novelCard() }, controls = controls, formatCount = app.actions::count,
            coverWidth = if (following) 88.dp else 104.dp, showFavoriteCount = formatBadge == null,
            coverBadge = formatBadge, onOpenAuthor = openAuthor, onTagClick = search,
            onSeriesClick = { app.navigate(Destination.Listing(Query(Feed.SERIES, id = it))) },
            modifier = gestures, rank = rank, selectionMode = selecting,
            selected = selected, onToggleSelect = { open(work) },
        )
    }
}

@Composable
internal fun BadgeText(value: String, color: Color = Color.Black.copy(alpha = 0.62f)) {
    Text(value, Modifier.background(color, AppShapes.small).padding(horizontal = Spacing.sm, vertical = 3.dp),
        style = MaterialTheme.typography.labelMedium, color = Color.White, maxLines = 1)
}

@Composable
internal fun RowCard(seed: Work, selected: Boolean, selecting: Boolean, open: (Work) -> Unit) {
    val app = LocalApp.current
    val work = app.shown(seed)
    val person = work.kind == Kind.USER
    val author = work.creator
    if (!selecting && person) {
        val prefs by app.library.preferences.collectAsState()
        val account by app.accounts.state.collectAsState()
        CreatorProfileLayout(
            profile = remember(work, prefs) { work.creatorProfile { it.allowedBy(prefs) } },
            followed = author.followed,
            followEnabled = author.id > 0 && author.id != account.active?.uid && !app.busy("follow:${author.id}"),
            onToggle = { app.follow(author) },
            onClick = { open(work) },
        )
        return
    }
    if (!selecting && work.kind == Kind.SERIES) {
        SeriesCardLayout(
            resources = pixivCardResources,
            data = work.seriesCard(),
            formatCharacters = app.actions::novelCount,
            onClick = { open(work) },
            onOpenAuthor = {
                if (author.id > 0) app.navigate(Destination.Detail(Work(author.id, Kind.USER, author.name, author, author.avatar)))
            },
        )
        return
    }
    val scheme = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    Surface(
        modifier = Modifier.fillMaxWidth().pressScale(interactions),
        onClick = { open(work) }, interactionSource = interactions,
        shape = AppShapes.large, color = if (selected) scheme.secondaryContainer else scheme.surfaceContainerLow,
    ) {
        Row(Modifier.padding(Spacing.mdPlus).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (!work.cover.isNullOrBlank()) {
                PixivImage(work.cover, if (person) Modifier.size(Sizes.s64).clip(CircleShape)
                    else Modifier.width(104.dp).aspectRatio(if (work.isNovel) 0.75f else 1f).clip(AppShapes.card),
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
                    if (selecting) Checkbox(selected, { open(work) })
                }
                if (!person) Byline(work.creator, enabled = !selecting)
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
