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
import com.pixiv.reader.core.common.config.coverAspectRatio
import com.pixiv.reader.core.common.model.NovelCardData
import com.pixiv.reader.core.ui.component.actions.rememberBlockedCard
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
) {
    val app = LocalApp.current
    val work = app.shown(seed)
    val actions = app.menuActions(work, menu.localOnly)
    val showMenu = { if (actions != null) menu.actions = work }
    val block = rememberBlockedCard(work.key, blocked, { open(work) }, {
        app.message(Res.string.card_msg_blocked_no_detail)
    }, showMenu)
    val known = !menu.stored || app.knownBookmark(work)
    val bookmark = if (actions?.canBookmark != true) null else CardBookmark(
        checked = known && work.bookmarked,
        toggle = {
            val privateOnly = app.library.preferences.value.privateFavorites
            if (menu.stored) app.bookmarkStored(work, privateOnly)
            else app.bookmark(work, !work.bookmarked, privateOnly)
        },
        edit = if (known) ({ menu.bookmark = work }) else null,
        enabled = !app.busy(work),
    )
    val author = work.creator
    val openAuthor = {
        if (author.id > 0) app.navigate(Destination.Detail(Work(author.id, Kind.USER, author.name, author, author.avatar)))
    }
    val search = { tag: String ->
        app.navigate(Destination.Listing(Query(if (work.isNovel) Feed.SEARCH_NOVELS else Feed.SEARCH, tag)))
    }
    val gestures = modifier.contextMenu(!selecting && actions != null, showMenu)
    if (work.isImage) {
        val tags = remember(work.tags) { work.tags.map(String::trim).filter(String::isNotBlank) }
        IllustCardLayout(
            resources = pixivCardResources,
            title = work.title,
            coverUrl = LocalIllustDisplayConfig.current.thumbQuality.chooseCover(work.cover, work.pages.firstOrNull()),
            aspectRatio = coverAspectRatio(work.width, work.height),
            coverHeight = fallbackCoverHeight(work.id),
            cover = if (downloaded == null) null else { image ->
                // 缺页也保留本地封面槽，避免回退到远端封面或向加载器提交无效下标。
                val page = remember(downloaded) {
                    downloaded.imagePages().slot(0)?.let { DownloadPage(downloaded.key, it, downloaded.owner) }
                }
                PixivImage(null, image, work.title, downloaded = page)
            },
            download = downloadStatus,
            author = if (author.id > 0 || author.name.isNotBlank()) CardAuthor(author.name, author.avatar) else null,
            tags = tags,
            isAi = work.ai,
            pageCount = work.pageCount,
            bookmarkCount = if (work.favorites > 0) app.actions.count(work.favorites) else null,
            block = block,
            bookmark = bookmark,
            onOpenAuthor = openAuthor,
            onTagClick = if (selecting) null else search,
            modifier = gestures.fillMaxWidth(),
            compact = compact,
            rank = rank,
            selectionMode = selecting,
            selected = selected,
            onToggleSelect = { open(work) },
        )
    } else {
        val novel = remember(work) {
            NovelCardData(
                id = work.id, title = work.title, coverUrl = work.cardCover ?: work.cover,
                authorId = author.id, authorName = author.name, authorAvatarUrl = author.avatar,
                publishDate = work.date, seriesTitle = work.seriesTitle, seriesId = work.seriesId,
                favoriteCount = work.favorites, wordCount = work.wordCount,
                tags = work.cardTags ?: work.tags.take(6), isFavorite = work.bookmarked,
                serverMuted = work.muted, isR18 = work.adult, isAi = work.ai,
            )
        }
        NovelCardLayout(
            resources = pixivCardResources,
            novel = novel,
            block = block,
            bookmark = bookmark,
            favoriteCount = app.actions.count(novel.favoriteCount),
            wordCount = app.actions.count(novel.wordCount),
            coverWidth = if (following) 88.dp else 104.dp,
            showFavoriteCount = formatBadge == null,
            coverBadge = formatBadge,
            onOpenAuthor = openAuthor,
            onTagClick = search,
            onSeriesClick = { app.navigate(Destination.Listing(Query(Feed.SERIES, id = it))) },
            modifier = gestures,
            rank = rank,
            selectionMode = selecting,
            selected = selected,
            onToggleSelect = { open(work) },
        ) {
            if (!novel.coverUrl.isNullOrBlank()) PixivImage(novel.coverUrl, Modifier.fillMaxSize(), novel.title)
        }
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
        val covers = remember(work.previews, prefs) {
            work.previews.orEmpty().filter { it.allowedBy(prefs) }.mapNotNull { it.cardCover ?: it.cover }
        }
        CreatorProfileLayout(
            profile = CreatorProfile(author.id, author.name, author.avatar, covers, author.followed),
            followed = author.followed,
            followEnabled = author.id > 0 && author.id != account.active?.uid && !app.busy("follow:${author.id}"),
            onToggle = { app.follow(author) },
            onClick = { open(work) },
        ) { url, title, modifier -> PixivImage(url, modifier, title) }
        return
    }
    if (!selecting && work.kind == Kind.SERIES) {
        SeriesCardLayout(
            resources = pixivCardResources,
            data = SeriesCardData(
                title = work.title, caption = work.caption, coverUrl = work.cover,
                partsCount = work.pageCount, totalChars = work.wordCount, isConcluded = work.concluded,
                authorName = author.name, authorAvatarUrl = author.avatar, updatedAt = work.date.take(10),
            ),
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
