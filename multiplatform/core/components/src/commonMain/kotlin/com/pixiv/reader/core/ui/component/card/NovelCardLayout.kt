package com.pixiv.reader.core.ui.component.card

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.model.NovelCardData
import com.pixiv.reader.core.ui.component.actions.BlockedOverlay
import com.pixiv.reader.core.ui.component.actions.BlockedRevealBadge
import com.pixiv.reader.core.ui.component.actions.CardBlockGesture
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors

@Composable
fun NovelCardLayout(
    novel: NovelCardData,
    block: CardBlockGesture,
    bookmark: CardBookmark?,
    favoriteCount: String,
    wordCount: String,
    onOpenAuthor: () -> Unit,
    onTagClick: (String) -> Unit,
    onSeriesClick: (Long) -> Unit,
    resources: CardResources,
    modifier: Modifier = Modifier,
    rank: Int? = null,
    showFavoriteCount: Boolean = true,
    coverBadge: (@Composable () -> Unit)? = null,
    coverWidth: Dp = 104.dp,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    detailSelection: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
    cover: @Composable () -> Unit,
) {
    val badgeStyle = MaterialTheme.typography.labelMedium.copy(
        fontWeight = FontWeight.SemiBold,
        color = Color.White,
    )

    // 手势留在整张卡片上，悬停和按压反馈放在 Card 内部绘制，复用圆角裁剪。
    val cardInteraction = remember { MutableInteractionSource() }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .pressScale(cardInteraction)
            .then(detailSelection)
            .workCardClicks(block, resources, cardInteraction, null, selectionMode, selected, onToggleSelect),
        border = if (selectionMode && selected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
        ),
        shape = AppShapes.large,
    ) {
        Box(Modifier.indication(cardInteraction, LocalIndication.current)) {
            Column(
                modifier = Modifier
                    .padding(Spacing.mdPlus)
                    .then(if (block.state.isMasked) Modifier.blur(12.dp) else Modifier),
            ) {
                // 封面宽固定且比例恒为 3:4，直接给确定行高替代 IntrinsicSize.Min 避免双遍固有测量
                val coverHeight = coverWidth * 4f / 3f
                Row(modifier = Modifier.fillMaxWidth().height(coverHeight)) {
                    Box(
                        modifier = Modifier
                            .width(coverWidth)
                            .fillMaxHeight()
                            .then(coverModifier)
                            .clip(AppShapes.card)
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    ) {
                        cover()
                        // 封面仅 104dp 宽，纵列堆叠排名与已屏蔽角标防横向重叠裁剪
                        Column(
                            modifier = Modifier.align(Alignment.TopStart),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                        ) {
                            if (rank != null) {
                                CardRankBadge(rank, MaterialTheme.typography.titleMedium, Modifier.padding(Spacing.xsPlus))
                            }
                            if (block.state.isRevealed) {
                                Box(modifier = Modifier.padding(horizontal = Spacing.xsPlus)) {
                                    BlockedRevealBadge(resources)
                                }
                            }
                        }
                        if (coverBadge != null) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(Spacing.xsPlus),
                            ) {
                                coverBadge()
                            }
                        }
                        // 底端渐变遮罩确保纯白封面上白字对比度 ≥4.5:1
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(
                                    Brush.verticalGradient(
                                        0f to Color.Transparent,
                                        0.35f to Color.Black.copy(alpha = 0.55f),
                                        1f to ImageScrim,
                                    ),
                                )
                                .padding(top = Spacing.md, bottom = Spacing.sm, start = Spacing.xs, end = Spacing.xs),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            if (showFavoriteCount) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Filled.Favorite,
                                        contentDescription = null,
                                        tint = MaterialTheme.extendedColors.favoriteOnScrim,
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Text(
                                        text = favoriteCount,
                                        style = badgeStyle,
                                        modifier = Modifier.padding(start = 3.dp),
                                    )
                                }
                            }
                            Text(
                                text = wordCount,
                                style = badgeStyle,
                            )
                        }
                    }

                    Column(
                        modifier = Modifier
                            .padding(start = Spacing.mdPlus)
                            .weight(1f)
                            .fillMaxHeight(),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = novel.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (selectionMode) {
                                Box(
                                    modifier = Modifier.size(Sizes.s40),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                                        contentDescription = null,
                                        tint = if (selected) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(Sizes.s24),
                                    )
                                }
                            } else if (bookmark != null) {
                                CardBookmarkButton(bookmark, resources, onCover = false)
                            }
                        }
                        val seriesId = novel.seriesId?.takeIf { it > 0 }
                        if (!novel.seriesTitle.isNullOrBlank()) {
                            Row(
                                modifier = Modifier
                                    .padding(top = Spacing.xsPlus)
                                    .clip(AppShapes.tiny)
                                    .then(
                                        if (!selectionMode && seriesId != null) {
                                            Modifier.clickable(onClick = { onSeriesClick(seriesId) })
                                        } else {
                                            Modifier
                                        },
                                    )
                                    .padding(end = Spacing.xs, bottom = Spacing.xxs),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(14.dp),
                                )
                                Text(
                                    text = novel.seriesTitle ?: "",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(start = Spacing.xs),
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            AuthorLink(
                                image = resources.image,
                                name = novel.authorName,
                                avatarUrl = novel.authorAvatarUrl,
                                avatarSize = Sizes.s28,
                                style = MaterialTheme.typography.bodyMedium.copy(color = MaterialTheme.colorScheme.onSurfaceVariant),
                                onClick = if (selectionMode) null else onOpenAuthor,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (!novel.publishDate.isNullOrBlank()) {
                                Text(
                                    text = novel.publishDate?.take(10) ?: "",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.outline,
                                )
                            }
                        }
                    }
                }

                WorkCardTags(novel.tags, 5, Spacing.smPlus, if (selectionMode) null else onTagClick)
            }
            // 遮罩置于最上层接管手势，屏蔽期间拦截下层标签/作者/收藏点击；多选态透传勾选
            if (block.state.isMasked) {
                BlockedOverlay(
                    resources = resources,
                    modifier = Modifier.matchParentSize(),
                    onClick = if (selectionMode) onToggleSelect ?: {} else block.onClick,
                    onLongClick = if (selectionMode) null else block.onLongClick,
                )
            }
        }
    }
}
