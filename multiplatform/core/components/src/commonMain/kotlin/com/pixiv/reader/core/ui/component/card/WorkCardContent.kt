package com.pixiv.reader.core.ui.component.card

import com.pixiv.reader.core.ui.component.actions.CardMenu
import com.pixiv.reader.core.ui.component.actions.CardBlockRules
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import com.pixiv.reader.core.ui.component.detail.HeroSeedStore
import com.pixiv.reader.core.ui.component.detail.LocalHeroMorphEnabled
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

class CardControls(val block: CardBlockGesture, val bookmark: CardBookmark?, val menu: (() -> Unit)?)

/** 历史快照中未知的收藏不能被当成未收藏。首次点击先回查，已确认的覆盖值跟随列表更新。 */
@Composable
fun <T> rememberCardControls(
    work: Work,
    menu: CardMenu<T>?,
    payload: () -> T,
    confirmed: Boolean?,
    onClick: () -> Unit,
    onBlocked: () -> Unit,
    onToggle: ((Boolean) -> Unit)?,
    onEdit: (Work, Boolean) -> Unit,
    onUnknown: (() -> Unit)? = null,
    rules: () -> CardBlockRules = { CardBlockRules.Empty },
    blocked: Boolean? = null,
    localOnly: Boolean = false,
    signedIn: Boolean = true,
    localFeedback: Boolean = false,
    enabled: Boolean = true,
    preview: Boolean = false,
): CardControls {
    val key = work.blockKey
    val favorite = work.bookmarked
    var local by remember(key, favorite) { mutableStateOf(favorite) }
    val known = confirmed != null || onUnknown == null
    val checked = confirmed ?: (known && local)
    val show = menu?.takeIf { work.id > 0L }?.let {
        { it.show(work, payload(), checked.takeIf { known }, localOnly) }
    }
    val hero = LocalHeroMorphEnabled.current
    val masked by remember(work, rules, blocked) {
        derivedStateOf {
            blocked ?: rules().blocks(work.targetType, work.id, work.creator.id, work.muted, work.cardTags ?: work.tags) { it }
        }
    }
    val block = rememberBlockedCard(key, masked, {
        if (preview) {
            val cover = if (work.isNovel) novelCoverKey(work.id) else illustCoverKey(work.id)
            val ratio = if (work.isNovel) 0.75f else coverAspectRatio(work.width, work.height)
            HeroSeedStore.seed(cover, HeroSeed(work.cover.orEmpty(), ratio, work.title, work.creator.name), activateHero = hero)
        }
        onClick()
    }, onBlocked, show)
    val bookmark = onToggle?.takeIf { !localOnly && signedIn && work.id > 0L }?.let { toggle ->
        CardBookmark(
            checked = checked, enabled = enabled,
            toggle = {
                if (!known) onUnknown() else {
                    if (localFeedback) local = !checked
                    toggle(!checked)
                }
            },
            edit = if (known && menu != null) ({ onEdit(work, checked) }) else null,
        )
    }
    return CardControls(block, bookmark, show)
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
