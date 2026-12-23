package com.pixiv.reader.core.ui.component.card

import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.actions.BlockedOverlay
import com.pixiv.reader.core.ui.component.actions.BlockedRevealBadge
import com.pixiv.reader.core.ui.component.actions.CardBlockGesture
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.image.PixivImage
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.ImageScrim
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors
import kotlin.math.roundToInt

/** 封面、标记、操作热区及信息区由两端直接复用。数据和业务动作在宿主绑定。 */
class CardBookmark(
    val checked: Boolean,
    val toggle: () -> Unit,
    val edit: (() -> Unit)? = null,
    val enabled: Boolean = true,
)

class CardAuthor(val name: String?, val avatarUrl: String?)

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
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
    animation: (@Composable BoxScope.() -> Unit)? = null,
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
            .combinedClickable(
                interactionSource = cardInteraction,
                indication = LocalIndication.current,
                onClick = if (selectionMode) {
                    { onToggleSelect?.invoke(); Unit }
                } else {
                    block.onClick
                },
                onLongClick = if (selectionMode) null else block.onLongClick,
                onLongClickLabel = if (selectionMode) {
                    null
                } else {
                    block.onLongClick?.let { stringResource(R.string.card_action_menu_cd) }
                },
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
                if (cover != null) cover(imageModifier) else PixivImage(
                    url = coverUrl,
                    contentDescription = title,
                    modifier = imageModifier,
                    contentScale = ContentScale.Crop,
                )
                animation?.invoke(this)
                Row(
                    modifier = Modifier.align(Alignment.TopStart).padding(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                ) {
                    if (rank != null) {
                        Box(
                            modifier = Modifier
                                .clip(rankBadgeShape(rank))
                                .background(ImageScrim)
                                .padding(horizontal = Spacing.sm, vertical = 3.dp),
                        ) {
                            Text(
                                text = "$rank",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                fontStyle = FontStyle.Italic,
                                color = rankColor(rank) ?: Color.White,
                            )
                        }
                    }
                    if (isAi) {
                        Box(
                            modifier = Modifier
                                .clip(AppShapes.small)
                                .background(ImageScrim)
                                .padding(horizontal = Spacing.sm, vertical = 3.dp),
                        ) {
                            Text(
                                text = "AI",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                            )
                        }
                    }
                    if (pageCount > 1) {
                        Box(
                            modifier = Modifier
                                .clip(AppShapes.small)
                                .background(ImageScrim)
                                .padding(horizontal = Spacing.sm, vertical = 3.dp),
                        ) {
                            Text(
                                text = "${pageCount}P",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White,
                            )
                        }
                    }
                    if (block.state.isRevealed) {
                        BlockedRevealBadge()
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
                    val favoriteInteraction = remember { MutableInteractionSource() }
                    val haptic = rememberHapticCue()
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(Sizes.s48)
                            .combinedClickable(
                                interactionSource = favoriteInteraction,
                                indication = null,
                                role = Role.Button,
                                enabled = bookmark.enabled,
                                onClick = bookmark.toggle,
                                onLongClick = bookmark.edit?.let { edit ->
                                    {
                                        haptic(PixivHaptics.HapticCue.SELECT)
                                        edit()
                                    }
                                },
                                onLongClickLabel = bookmark.edit?.let { stringResource(R.string.card_heart_long_press_cd) },
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(Sizes.s32)
                                .clip(CircleShape)
                                .background(ImageScrim)
                                .indication(favoriteInteraction, ripple(bounded = true, color = Color.White)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = if (bookmark.checked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                                contentDescription = if (bookmark.checked) stringResource(R.string.unfavorite) else stringResource(R.string.favorite),
                                tint = if (bookmark.checked) MaterialTheme.extendedColors.favoriteOnScrim else Color.White,
                                modifier = Modifier.size(Sizes.s18),
                            )
                        }
                    }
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
                        is DownloadBadge.Running -> {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                LinearWavyProgressIndicator(
                                    progress = { badge.progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = stringResource(R.string.download_progress, (badge.progress * 100).roundToInt()),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                        DownloadBadge.Failed -> {
                            Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                                LinearWavyProgressIndicator(
                                    progress = { 1f },
                                    modifier = Modifier.fillMaxWidth(),
                                    color = MaterialTheme.colorScheme.error,
                                )
                                Text(
                                    text = stringResource(R.string.download_failed_short),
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
                                .clickable(onClick = onOpenAuthor)
                                .padding(end = Spacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                        ) {
                            UserAvatar(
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
                    if (onTagClick != null && tags.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier.padding(top = Spacing.xs),
                            horizontalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                            verticalArrangement = Arrangement.spacedBy(Spacing.xsPlus),
                        ) {
                            tags.take(3).forEach { tag ->
                                TagChip(text = "#$tag", onClick = { onTagClick(tag) }, compact = true)
                            }
                            if (tags.size > 3) {
                                TagChip(text = "+${tags.size - 3}", onClick = null, compact = true)
                            }
                        }
                    }
                }
            }
        }
        // 遮罩置于最上层接管手势，屏蔽期间拦截下层作者行/收藏/标签点击
        if (block.state.isMasked) {
            BlockedOverlay(
                modifier = Modifier.matchParentSize(),
                onClick = if (selectionMode) ({ onToggleSelect?.invoke(); Unit }) else block.onClick,
                onLongClick = if (selectionMode) null else block.onLongClick,
            )
        }
    }
}

sealed interface DownloadBadge {
    data object None : DownloadBadge

    data class Running(val progress: Float) : DownloadBadge

    data object Failed : DownloadBadge
}
