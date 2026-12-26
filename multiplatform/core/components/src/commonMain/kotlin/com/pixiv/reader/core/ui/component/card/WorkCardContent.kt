package com.pixiv.reader.core.ui.component.card

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.config.coverAspectRatio
import com.pixiv.reader.core.common.model.NovelCardData
import com.pixiv.reader.core.ui.component.actions.CardBlockGesture
import com.pixiv.reader.core.ui.component.actions.rememberBlockedCard
import com.pixiv.reader.core.ui.component.detail.heroBoundsModifier
import com.pixiv.reader.core.ui.component.detail.illustCoverKey
import com.pixiv.reader.core.ui.component.detail.novelCoverKey
import com.pixiv.reader.core.ui.component.layout.workDetailSelection
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.shared.Work

class CardControls(val block: CardBlockGesture, val bookmark: CardBookmark?)

/** 历史快照中未知的收藏不能被当成未收藏。首次点击先回查，已确认的覆盖值跟随列表更新。 */
@Composable
fun rememberCardControls(
    key: String,
    blocked: Boolean,
    initial: Boolean,
    confirmed: Boolean?,
    onClick: () -> Unit,
    onBlocked: () -> Unit,
    onMenu: ((Boolean?) -> Unit)?,
    onToggle: ((Boolean) -> Unit)?,
    onEdit: ((Boolean) -> Unit)?,
    onUnknown: (() -> Unit)? = null,
    localFeedback: Boolean = false,
    enabled: Boolean = true,
): CardControls {
    var local by remember(key, initial) { mutableStateOf(initial) }
    val known = confirmed != null || onUnknown == null
    val checked = confirmed ?: (known && local)
    val block = rememberBlockedCard(key, blocked, onClick, onBlocked, onMenu?.let { show ->
        { show(checked.takeIf { known }) }
    })
    val bookmark = onToggle?.let { toggle ->
        CardBookmark(
            checked = checked, enabled = enabled,
            toggle = {
                if (!known) onUnknown?.invoke() else {
                    if (localFeedback) local = !checked
                    toggle(!checked)
                }
            },
            edit = onEdit?.takeIf { known }?.let { edit -> { edit(checked) } },
        )
    }
    return CardControls(block, bookmark)
}

@Composable
fun ArtworkCard(
    work: Work,
    controls: CardControls,
    onOpenAuthor: () -> Unit,
    onTagClick: ((String) -> Unit)?,
    formatCount: (Int) -> String,
    coverHeight: Dp,
    compact: Boolean,
    modifier: Modifier = Modifier,
    coverUrl: String? = work.cover,
    rank: Int? = null,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    download: DownloadBadge = DownloadBadge.None,
    cover: (@Composable (Modifier) -> Unit)? = null,
    animation: (@Composable BoxScope.(Int) -> Unit)? = null,
) {
    val author = work.creator
    IllustCardLayout(
        resources = pixivCardResources, title = work.title, coverUrl = coverUrl,
        aspectRatio = coverAspectRatio(work.width, work.height), coverHeight = coverHeight,
        author = if (author.id > 0 || author.name.isNotBlank()) CardAuthor(author.name, author.avatar) else null,
        tags = remember(work.tags) { work.tags.map(String::trim).filter(String::isNotBlank) },
        isAi = work.ai, pageCount = work.pageCount,
        bookmarkCount = work.favorites.takeIf { it > 0 }?.let(formatCount),
        block = controls.block, bookmark = controls.bookmark,
        onOpenAuthor = onOpenAuthor, onTagClick = onTagClick.takeUnless { selectionMode },
        modifier = modifier, compact = compact, rank = rank,
        selectionMode = selectionMode, selected = selected, onToggleSelect = onToggleSelect,
        detailSelection = Modifier.workDetailSelection(work.id, false, selectionMode, AppShapes.cardLarge),
        coverModifier = Modifier.heroBoundsModifier(illustCoverKey(work.id), onlyWhenActive = true),
        download = download, cover = cover, animation = animation,
    )
}

@Composable
fun NovelCardContent(
    novel: NovelCardData,
    controls: CardControls,
    onOpenAuthor: () -> Unit,
    onTagClick: (String) -> Unit,
    onSeriesClick: (Long) -> Unit,
    formatCount: (Int) -> String,
    modifier: Modifier = Modifier,
    rank: Int? = null,
    showFavoriteCount: Boolean = true,
    coverBadge: (@Composable () -> Unit)? = null,
    coverWidth: Dp = 104.dp,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
) {
    NovelCardLayout(
        resources = pixivCardResources, novel = novel, block = controls.block, bookmark = controls.bookmark,
        favoriteCount = formatCount(novel.favoriteCount), wordCount = formatCount(novel.wordCount),
        onOpenAuthor = onOpenAuthor, onTagClick = onTagClick, onSeriesClick = onSeriesClick,
        modifier = modifier, rank = rank, showFavoriteCount = showFavoriteCount,
        coverBadge = coverBadge, coverWidth = coverWidth,
        selectionMode = selectionMode, selected = selected, onToggleSelect = onToggleSelect,
        detailSelection = Modifier.workDetailSelection(novel.id, true, selectionMode, AppShapes.large),
        coverModifier = Modifier.heroBoundsModifier(novelCoverKey(novel.id), onlyWhenActive = true),
    ) {
        if (!novel.coverUrl.isNullOrBlank()) pixivCardResources.image(novel.coverUrl, novel.title, Modifier.fillMaxSize())
    }
}
