package com.pixiv.reader.core.ui.component.card

import com.pixiv.reader.core.ui.component.actions.androidCardControls
import com.pixiv.reader.core.network.model.cardWork
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.config.coverAspectRatio
import com.pixiv.reader.core.common.format.formatCount
import com.pixiv.reader.core.network.ugoira.UgoiraLoader
import com.pixiv.reader.core.ui.component.actions.CardBlockRules
import com.pixiv.reader.core.ui.component.actions.LocalCardActionsHost
import com.pixiv.reader.core.ui.component.detail.IllustBrowseSessionStore
import com.pixiv.reader.core.ui.component.grid.LocalIllustDisplayConfig
import com.pixiv.reader.core.ui.component.image.UgoiraCardPlayer

/**
 * 封面按 `illust.width/height` 计算 `aspectRatio` 完整显示；无宽高时回退 [coverHeight] 固定高度 + Crop
 * 可能裁剪中间，调用方应尽量提供宽高。[browseItems] 仅在点击进入详情时读取，沿用列表的内容筛选。
 */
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
    localOnly: Boolean = false,
    browseItems: (() -> List<Illust>)? = null,
    coverPreview: (@Composable () -> String?)? = null,
) {
    val actions = LocalCardActionsHost.current
    val config = LocalIllustDisplayConfig.current
    val card = remember(illust, config.thumbQuality) { illust.cardWork(config.thumbQuality) }
    val locale = LocalLocale.current.platformLocale
    val controls = androidCardControls(
        targetId = card.id, title = card.title, coverUrl = card.cover,
        authorId = illust.user?.id, authorName = illust.user?.name,
        tags = card.tags, serverMuted = card.muted, favorite = card.bookmarked, localOnly = localOnly,
        payload = { illust.copy(is_bookmarked = null) },
        onClick = {
            if (coverPreview == null && browseItems != null) {
                IllustBrowseSessionStore.publish(browseItems(), card.id, actions?.blockRules ?: CardBlockRules.Empty)
            }
            onClick()
        },
        onToggle = onToggleFavorite, onUnknown = onBookmarkUnknown, illust = illust,
        aspectRatio = coverAspectRatio(card.width, card.height), preview = coverPreview == null,
    )
    ArtworkCard(
        work = card, controls = controls, onOpenAuthor = onOpenAuthor, onTagClick = onTagClick,
        formatCount = { formatCount(it.toLong(), locale) }, coverHeight = coverHeight, compact = config.compactCard,
        modifier = modifier, coverUrl = if (coverPreview == null) card.cover else coverPreview(),
        rank = rank, selectionMode = selectionMode, selected = selected, onToggleSelect = onToggleSelect,
        download = download,
        animation = if (ugoiraLoader != null && illust.isGif()) {
            { maxDecodeSize ->
                UgoiraCardPlayer(
                    loader = ugoiraLoader,
                    illustId = illust.id,
                    maxDecodeSize = maxDecodeSize,
                    modifier = Modifier.matchParentSize(),
                )
            }
        } else null,
    )
}
