package com.pixiv.reader.core.ui.component.card

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Indication
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.actions.BlockedOverlay
import com.pixiv.reader.core.ui.component.actions.BlockedRevealBadge
import com.pixiv.reader.core.ui.component.actions.CardBlockGesture
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors
import com.pixiv.reader.shared.design.TabletText as Text

/** 封面、标记、操作热区及信息区由两端直接复用。数据和业务动作在宿主绑定。 */
class CardBookmark(
    val checked: Boolean,
    val toggle: () -> Unit,
    val edit: (() -> Unit)? = null,
    val enabled: Boolean = true,
)

class CardAuthor(val name: String?, val avatarUrl: String?)

@Composable
fun IllustCardLayout(
    title: String,
    coverUrl: String?,
    aspectRatio: Float?,
    coverHeight: Dp,
    author: CardAuthor?,
    tags: List<String>,
    isAi: Boolean,
    pageCount: Int,
    bookmarkCount: String?,
    block: CardBlockGesture,
    bookmark: CardBookmark?,
    onOpenAuthor: () -> Unit,
    onTagClick: ((String) -> Unit)?,
    resources: CardResources,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    rank: Int? = null,
    selectionMode: Boolean = false,
    selected: Boolean = false,
    onToggleSelect: (() -> Unit)? = null,
    detailSelection: Modifier = Modifier,
    coverModifier: Modifier = Modifier,
    download: DownloadBadge = DownloadBadge.None,
    cover: (@Composable (Modifier) -> Unit)? = null,
    animation: (@Composable BoxScope.(maxDecodeSize: Int) -> Unit)? = null,
) {
    val showInfoFooter = !compact || download != DownloadBadge.None
    // 共享 interactionSource：pressScale 须与 combinedClickable 共用 source 才能收到 pressed 态
    val cardInteraction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .pressScale(cardInteraction)
            .clip(AppShapes.cardLarge)
            .then(detailSelection)
            .then(
                if (selectionMode && selected) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, AppShapes.cardLarge)
                } else {
                    Modifier
                },
            )
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .workCardClicks(
                block, resources, cardInteraction, LocalIndication.current, selectionMode, selected, onToggleSelect,
            ),
    ) {
        Column(
            modifier = Modifier.then(if (block.state.isMasked) Modifier.blur(16.dp) else Modifier),
        ) {
            // 共享边界挂在封面容器且须显式补顶部圆角：sharedBounds 在 overlay 中渲染会绕过父级裁剪。
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(coverModifier)
                    .clip(if (showInfoFooter) AppShapes.cardLargeTop else AppShapes.cardLarge),
            ) {
                val imageModifier = Modifier.fillMaxWidth().then(
                    if (aspectRatio != null) Modifier.aspectRatio(aspectRatio) else Modifier.height(coverHeight),
                )
                if (cover != null) cover(imageModifier) else resources.image(coverUrl, title, imageModifier)
                if (animation != null) {
                    BoxWithConstraints(Modifier.matchParentSize()) { animation(constraints.maxWidth) }
                }
                Row(
                    modifier = Modifier.align(Alignment.TopStart).padding(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                ) {
                    if (rank != null) CardRankBadge(rank, MaterialTheme.typography.labelLarge)
                    if (isAi) CoverLabel("AI")
                    if (pageCount > 1) CoverLabel("${pageCount}P")
                    if (block.state.isRevealed) {
                        BlockedRevealBadge(resources)
                    }
                }
                // 多选模式在右上角显示勾选圆标并屏蔽收藏按钮，避免误触收藏
                if (selectionMode) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(Spacing.sm)
                            .size(Sizes.s28)
                            .clip(CircleShape)
                            .background(if (selected) MaterialTheme.colorScheme.surface else ImageScrim),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Outlined.Circle,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else Color.White,
                            modifier = Modifier.size(Sizes.s24),
                        )
                    }
                } else if (bookmark != null) {
                    CardBookmarkButton(bookmark, resources, onCover = true, modifier = Modifier.align(Alignment.TopEnd))
                }
                if (bookmarkCount != null) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(Spacing.xsPlus)
                            .clip(AppShapes.small)
                            .background(ImageScrim)
                            .padding(horizontal = Spacing.sm, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Favorite,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = bookmarkCount,
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White,
                        )
                    }
                }
            }
            if (showInfoFooter) {
                Column(modifier = Modifier.padding(Spacing.smPlus)) {
                    when (val badge = download) {
                        is DownloadBadge.Running -> DownloadProgress(badge, resources)
                        DownloadBadge.Failed -> {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                LinearWavyProgressIndicator(
                                    progress = { 1f },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.error,
                                )
                                Text(
                                    text = resources.downloadFailed(),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                        DownloadBadge.None -> Text(
                            text = title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (author != null) {
                        Row(
                            modifier = Modifier
                                .padding(top = Spacing.xsPlus)
                                .clip(AppShapes.small)
                                .then(if (selectionMode) Modifier else Modifier.clickable(onClick = onOpenAuthor))
                                .padding(end = Spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                        ) {
                            AvatarContent(
                                image = resources.image,
                                name = author.name,
                                avatarUrl = author.avatarUrl,
                                modifier = Modifier.size(Sizes.s20),
                            )
                            Text(
                                text = author.name.orEmpty(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    if (onTagClick != null) {
                        WorkCardTags(tags, 3, Spacing.xs, if (selectionMode) null else onTagClick)
                    }
                }
            }
        }
        // 遮罩置于最上层接管手势，屏蔽期间拦截下层作者行/收藏/标签点击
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.workCardClicks(
    block: CardBlockGesture,
    resources: CardResources,
    interaction: MutableInteractionSource,
    indication: Indication?,
    selectionMode: Boolean,
    selected: Boolean,
    onToggleSelect: (() -> Unit)?,
): Modifier = if (selectionMode) {
    selectable(selected, interactionSource = interaction, indication = indication, onClick = onToggleSelect ?: {})
} else {
    combinedClickable(
        interactionSource = interaction,
        indication = indication,
        onClick = block.onClick,
        onLongClick = block.onLongClick,
        onLongClickLabel = block.onLongClick?.let { resources.menu() },
    )
}

@Composable
internal fun CardRankBadge(rank: Int, style: TextStyle, modifier: Modifier = Modifier) {
    Box(modifier.clip(rankBadgeShape(rank)).background(ImageScrim).padding(horizontal = Spacing.sm, vertical = 3.dp)) {
        Text(
            text = "$rank",
            style = style,
            fontWeight = FontWeight.Bold,
            fontStyle = FontStyle.Italic,
            color = rankColor(rank) ?: Color.White,
        )
    }
}

@Composable
private fun CoverLabel(text: String) {
    Box(Modifier.clip(AppShapes.small).background(ImageScrim).padding(horizontal = Spacing.sm, vertical = 3.dp)) {
        Text(text, style = MaterialTheme.typography.labelMedium, color = Color.White)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CardBookmarkButton(
    bookmark: CardBookmark,
    resources: CardResources,
    onCover: Boolean,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptic = rememberHapticCue()
    val target = modifier.size(Sizes.s48)
    // 插画封面的反馈只画在 32dp 圆底内，点击热区和小说卡保持一致。
    Box(
        modifier = (if (onCover) target else target.clip(CircleShape)).combinedClickable(
            interactionSource = interaction,
            indication = if (onCover) null else ripple(bounded = true),
            role = Role.Button,
            enabled = bookmark.enabled,
            onClick = bookmark.toggle,
            onLongClick = bookmark.edit?.let { edit ->
                {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    edit()
                }
            },
            onLongClickLabel = bookmark.edit?.let { resources.editBookmark() },
        ),
        contentAlignment = Alignment.Center,
    ) {
        val heart = @Composable {
            Icon(
                imageVector = if (bookmark.checked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                contentDescription = resources.bookmark(bookmark.checked),
                tint = when {
                    onCover && bookmark.checked -> MaterialTheme.extendedColors.favoriteOnScrim
                    onCover -> Color.White
                    bookmark.checked -> MaterialTheme.extendedColors.favorite
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(if (onCover) Sizes.s18 else Sizes.s24),
            )
        }
        if (onCover) {
            Box(
                Modifier.size(Sizes.s32).clip(CircleShape).background(ImageScrim)
                    .indication(interaction, ripple(bounded = true, color = Color.White)),
                contentAlignment = Alignment.Center,
            ) { heart() }
        } else heart()
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkCardTags(tags: List<String>, limit: Int, top: Dp, onClick: ((String) -> Unit)?) {
    if (tags.isEmpty()) return
    FlowRow(
        modifier = Modifier.padding(top = top),
        horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
        verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
    ) {
        repeat(minOf(limit, tags.size)) { index ->
            val tag = tags[index]
            TagChip(text = "#$tag", onClick = onClick?.let { { it(tag) } }, compact = true)
        }
        if (tags.size > limit) TagChip(text = "+${tags.size - limit}", onClick = null, compact = true)
    }
}

@Composable
private fun DownloadProgress(badge: DownloadBadge.Running, resources: CardResources) {
    val percent = badge.percent().coerceIn(0, 100)
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
        LinearWavyProgressIndicator(
            progress = { percent / 100f },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.primary,
        )
        Text(
            text = resources.downloadProgress(percent),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
        )
    }
}

sealed interface DownloadBadge {
    data object None : DownloadBadge

    class Running(val percent: @Composable () -> Int) : DownloadBadge

    data object Failed : DownloadBadge
}
