package com.pixiv.reader.core.ui.component.card

import android.annotation.SuppressLint
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.google.gson.Gson
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import com.pixiv.reader.core.ui.component.actions.CardBlockRules
import com.pixiv.reader.core.ui.component.actions.LocalCardActionsHost
import com.pixiv.reader.core.ui.component.actions.LocalFavoriteActions
import com.pixiv.reader.core.ui.component.actions.LocalFavoriteState
import com.pixiv.reader.core.ui.component.actions.rememberCardBlockGesture
import com.pixiv.reader.core.ui.component.detail.HeroSeed
import com.pixiv.reader.core.ui.component.detail.HeroSeedStore
import com.pixiv.reader.core.ui.component.detail.IllustBrowseSessionStore
import com.pixiv.reader.core.ui.component.detail.LocalHeroMorphEnabled
import com.pixiv.reader.core.ui.component.detail.heroBoundsModifier
import com.pixiv.reader.core.ui.component.detail.illustCoverKey
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.grid.cardCoverUrl
import com.pixiv.reader.core.ui.component.image.UgoiraCardPlayer
import com.pixiv.reader.core.ui.component.layout.workDetailSelection
import com.pixiv.reader.core.ui.theme.AppShapes

/**
 * 封面按 `illust.width/height` 计算 `aspectRatio` 完整显示；无宽高时回退 [coverHeight] 固定高度 + Crop
 * 可能裁剪中间，调用方应尽量提供宽高。[browseItems] 仅在点击进入详情时读取，沿用列表的内容筛选。
 */
// scope 实际用到了（maxWidth 作为 ugoira 解码上限），IDE 误报"scope 未使用"
@SuppressLint("UnusedBoxWithConstraintsScope")
@Composable
fun IllustCard(
    illust: Illust,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    coverHeight: Dp = 150.dp,
    rank: Int? = null,
    onToggleFavorite: ((Boolean) -> Unit)? = null,
    onOpenAuthor: () -> Unit = {},
    onTagClick: ((String) -> Unit)? = null,
    ugoiraLoader: UgoiraLoader? = null,
    download: DownloadBadge = DownloadBadge.None,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    onBookmarkUnknown: (() -> Unit)? = null,
    browseItems: (() -> List<Illust>)? = null,
    coverPreview: (@Composable () -> String?)? = null,
) {
    // 基于根宿主单次采集快照按 ID 精准派生，零协程订阅且仅命中卡片重组
    val favoriteState = LocalFavoriteState.current
    val favoriteActions = LocalFavoriteActions.current
    val favoriteOverride by remember(favoriteState, illust.id) {
        derivedStateOf { favoriteState?.illustBookmarks?.value?.get(illust.id) }
    }
    var localFavorite by remember(illust.id, illust.is_bookmarked) {
        mutableStateOf(illust.is_bookmarked == true)
    }
    val bookmarkKnown = favoriteOverride != null || onBookmarkUnknown == null
    val favorite = favoriteOverride ?: (bookmarkKnown && localFavorite)
    val tagNames = remember(illust.tags) {
        illust.tags.orEmpty().mapNotNull { it.name?.trim() }.filter { it.isNotEmpty() }
    }
    val gson = PAYLOAD_GSON
    val actions = LocalCardActionsHost.current
    val heroMorphEnabled = LocalHeroMorphEnabled.current
    val displayConfig = LocalIllustDisplayConfig.current
    val coverUrl = illust.cardCoverUrl(displayConfig.thumbQuality)
    val block = rememberCardBlockGesture(
        targetType = "illust",
        targetId = illust.id,
        title = { illust.title },
        payload = { gson.toJson(illust.copy(is_bookmarked = null)) },
        coverUrl = { coverUrl },
        authorId = illust.user?.id,
        authorName = { illust.user?.name },
        onClick = {
            // 离线查看器不经过详情页，不会消费或清理在线封面快照。
            if (coverPreview == null) {
                if (browseItems != null) {
                    IllustBrowseSessionStore.publish(browseItems(), illust.id, actions?.blockRules ?: CardBlockRules.Empty)
                }
                HeroSeedStore.seed(
                    key = illustCoverKey(illust.id),
                    value = HeroSeed(
                        coverUrl = coverUrl.orEmpty(),
                        aspectRatio = if (illust.width > 0 && illust.height > 0) {
                            illust.width.toFloat() / illust.height.toFloat()
                        } else {
                            null
                        },
                    ),
                    activateHero = heroMorphEnabled,
                )
            }
            onClick()
        },
        tags = tagNames,
        serverMuted = illust.is_muted == true,
        illust = illust,
        isBookmarked = favorite.takeIf { bookmarkKnown },
    )
    val bookmark = onToggleFavorite?.let { toggle ->
        CardBookmark(
            checked = favorite,
            toggle = {
                if (!bookmarkKnown) {
                    onBookmarkUnknown()
                } else {
                    val next = !favorite
                    if (favoriteState == null && favoriteActions == null) localFavorite = next
                    toggle(next)
                }
            },
            edit = actions?.takeIf { bookmarkKnown }?.let { controller ->
                { controller.openQuickBookmark("illust", illust.id, favorite) }
            },
        )
    }
    val count = (illust.total_bookmarks ?: 0).toLong()
    IllustCardLayout(
        title = illust.title.orEmpty(),
        coverUrl = if (coverPreview == null) coverUrl else coverPreview(),
        aspectRatio = if (illust.width > 0 && illust.height > 0) illust.width.toFloat() / illust.height else null,
        coverHeight = coverHeight,
        author = illust.user?.let { CardAuthor(it.name, it.profile_image_urls?.best()) },
        tags = tagNames,
        isAi = illust.isAi(),
        pageCount = illust.page_count,
        bookmarkCount = if (count > 0) formatCount(count, LocalLocale.current.platformLocale) else null,
        block = block,
        bookmark = bookmark,
        onOpenAuthor = onOpenAuthor,
        onTagClick = onTagClick,
        modifier = modifier,
        compact = displayConfig.compactCard,
        rank = rank,
        selectionMode = selectionMode,
        selected = selected,
        onToggleSelect = onToggleSelect,
        detailSelection = Modifier.workDetailSelection(illust.id, false, selectionMode, AppShapes.cardLarge),
        coverModifier = Modifier.heroBoundsModifier(illustCoverKey(illust.id), onlyWhenActive = true),
        download = download,
        animation = if (ugoiraLoader != null && illust.isGif()) {
            {
                BoxWithConstraints(modifier = Modifier.matchParentSize()) {
                    val coverMaxSize = with(LocalDensity.current) { maxWidth.roundToPx() }
                    UgoiraCardPlayer(
                        loader = ugoiraLoader,
                        illustId = illust.id,
                        maxDecodeSize = coverMaxSize,
                        modifier = Modifier.matchParentSize(),
                    )
                }
            }
        } else null,
    )
}

// Gson 线程安全，共享单例避免每张卡片组合重复创建
private val PAYLOAD_GSON = Gson()
