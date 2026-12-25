package com.pixiv.reader.core.ui.component.card

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.google.gson.Gson
import com.pixiv.reader.core.common.format.formatCountForNovel
import com.pixiv.reader.core.common.model.NovelCardData
import com.pixiv.reader.core.ui.component.actions.LocalCardActionsHost
import com.pixiv.reader.core.ui.component.actions.LocalFavoriteActions
import com.pixiv.reader.core.ui.component.actions.LocalFavoriteState
import com.pixiv.reader.core.ui.component.actions.rememberCardBlockGesture
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import com.pixiv.reader.core.ui.component.detail.HeroSeedStore
import com.pixiv.reader.core.ui.component.detail.LocalHeroMorphEnabled
import com.pixiv.reader.core.ui.component.detail.heroBoundsModifier
import com.pixiv.reader.core.ui.component.detail.novelCoverKey
import com.pixiv.reader.core.ui.component.layout.workDetailSelection
import com.pixiv.reader.core.ui.theme.AppShapes

@Composable
fun NovelCard(
    novel: NovelCardData,
    onClick: () -> Unit,
    onOpenAuthor: () -> Unit,
    onToggleFavorite: ((Boolean) -> Unit)?,
    onTagClick: (String) -> Unit,
    onSeriesClick: (Long) -> Unit = {},
    rank: Int? = null,
    showFavoriteCount: Boolean = true,
    coverBadge: (@Composable () -> Unit)? = null,
    coverWidth: Dp = 104.dp,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    onBookmarkUnknown: (() -> Unit)? = null,
    localOnly: Boolean = false,
) {
    // 基于根宿主单次采集快照按 ID 精准派生，零协程订阅且仅命中卡片重组
    val favoriteState = LocalFavoriteState.current
    val favoriteActions = LocalFavoriteActions.current
    val favoriteOverride by remember(favoriteState, novel.id) {
        derivedStateOf { favoriteState?.novelBookmarks?.value?.get(novel.id) }
    }
    var localFavorite by remember(novel.id, novel.isFavorite) { mutableStateOf(novel.isFavorite) }
    val bookmarkKnown = favoriteOverride != null || onBookmarkUnknown == null
    val favorite = favoriteOverride ?: (bookmarkKnown && localFavorite)

    val gson = PAYLOAD_GSON
    val heroMorphEnabled = LocalHeroMorphEnabled.current
    val block = rememberCardBlockGesture(
        targetType = "novel",
        targetId = novel.id,
        title = { novel.title },
        payload = { gson.toJson(novel.copy(isFavorite = false)) },
        coverUrl = { novel.coverUrl },
        authorId = novel.authorId,
        authorName = { novel.authorName },
        onClick = {
            // 点击瞬间写入 3:4 封面快照供详情加载期占位衔接 morph
            HeroSeedStore.seed(
                key = novelCoverKey(novel.id),
                value = HeroSeed(novel.coverUrl.orEmpty(), 3f / 4f, novel.title, novel.authorName),
                activateHero = heroMorphEnabled,
            )
            onClick()
        },
        tags = novel.tags,
        serverMuted = novel.serverMuted,
        isBookmarked = favorite.takeIf { bookmarkKnown },
        localOnly = localOnly,
    )

    val actions = LocalCardActionsHost.current
    NovelCardLayout(
        resources = pixivCardResources,
        novel = novel,
        block = block,
        bookmark = if (localOnly || novel.id <= 0L || onToggleFavorite == null) null else CardBookmark(
            checked = favorite,
            toggle = {
                if (!bookmarkKnown) {
                    onBookmarkUnknown()
                } else {
                    val next = !favorite
                    if (favoriteState == null && favoriteActions == null) localFavorite = next
                    onToggleFavorite(next)
                }
            },
            edit = actions?.takeIf { bookmarkKnown }?.let { controller ->
                { controller.openQuickBookmark("novel", novel.id, favorite) }
            },
        ),
        favoriteCount = formatCountForNovel(novel.favoriteCount),
        wordCount = formatCountForNovel(novel.wordCount),
        onOpenAuthor = onOpenAuthor,
        onTagClick = onTagClick,
        onSeriesClick = onSeriesClick,
        modifier = modifier,
        rank = rank,
        showFavoriteCount = showFavoriteCount,
        coverBadge = coverBadge,
        coverWidth = coverWidth,
        selectionMode = selectionMode,
        selected = selected,
        onToggleSelect = onToggleSelect,
        detailSelection = Modifier.workDetailSelection(novel.id, true, selectionMode, AppShapes.large),
        coverModifier = Modifier.heroBoundsModifier(novelCoverKey(novel.id), onlyWhenActive = true),
    ) {
        AsyncImage(
            model = novel.coverUrl,
            contentDescription = novel.title,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize(),
        )
    }
}

// Gson 线程安全，共享单例避免每张卡片组合重复创建
private val PAYLOAD_GSON = Gson()
