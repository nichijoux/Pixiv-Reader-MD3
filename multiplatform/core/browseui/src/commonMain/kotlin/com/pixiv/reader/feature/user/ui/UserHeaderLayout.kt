package com.pixiv.reader.feature.user.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.ui.component.card.StatMetricItem
import com.pixiv.reader.core.ui.component.card.UserAvatar
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.feedback.SkeletonBlock
import com.pixiv.reader.core.ui.component.feedback.SkeletonLine
import com.pixiv.reader.core.ui.component.feedback.skeletonPulseColor
import com.pixiv.reader.core.ui.component.input.FollowPillButton
import com.pixiv.reader.core.ui.component.input.ProfileActionPill
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentPink
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.state.UserSection
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/** 简介默认截断行数：过长简介会挤压下方分区内容。 */
private const val MAX_COMMENT_LINES = 4

@Composable
fun UserProfileRow(
    user: AuthorInfo,
    isSelf: Boolean,
    isFollowed: Boolean,
    isFollowing: Boolean,
    isBlocked: Boolean,
    isBlocking: Boolean,
    onToggleFollow: () -> Unit,
    onFollowPrivately: () -> Unit,
    onToggleBlock: () -> Unit,
    onOpenAvatar: (String) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg)
            .padding(top = Spacing.sm, bottom = Spacing.sm),
    ) {
        UserAvatar(
            name = user.name,
            avatarUrl = user.avatar,
            modifier = Modifier.size(Sizes.s64),
            onClick = { user.avatar?.let(onOpenAvatar) },
        )
        Column(
            modifier = Modifier
                .padding(start = Spacing.md, end = Spacing.sm)
                .weight(1f),
        ) {
            Text(
                text = user.name.orEmpty(),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!user.account.isNullOrBlank()) {
                Text(
                    text = "@${user.account}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!isSelf) {
            EqualWidthPillRow(
                spacing = Spacing.sm,
                minButtonWidth = 68.dp,
            ) {
                FollowPillButton(
                    isFollowed = isFollowed,
                    enabled = !isFollowing,
                    onClick = onToggleFollow,
                    onLongClick = onFollowPrivately,
                )
                val haptic = rememberHapticCue()
                val scheme = MaterialTheme.colorScheme
                ProfileActionPill(
                    text = stringResource(if (isBlocked) Res.string.user_unblock else Res.string.user_block),
                    container = if (isBlocked) scheme.errorContainer else Color.Transparent,
                    content = if (isBlocked) scheme.onErrorContainer else scheme.onSurfaceVariant,
                    border = if (isBlocked) scheme.error.copy(alpha = 0.45f) else scheme.outline.copy(alpha = 0.5f),
                    enabled = !isBlocking,
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onToggleBlock()
                    },
                )
            }
        }
    }
}

/** 测量同行所有按钮自然宽高并统一到最大一项，保证中英文及已关注/已拉黑态下严格等宽等高。 */
@Composable
private fun EqualWidthPillRow(
    spacing: Dp,
    minButtonWidth: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        if (measurables.isEmpty()) {
            return@Layout layout(0, 0) {}
        }
        val gapPx = spacing.roundToPx()
        val totalGapPx = gapPx * (measurables.size - 1)
        val minBtnPx = minButtonWidth.roundToPx()
        val maxNaturalWidth = measurables.maxOf { it.maxIntrinsicWidth(constraints.maxHeight) }
        val rawTargetWidth = maxOf(maxNaturalWidth, minBtnPx)
        val targetWidth = if (constraints.hasBoundedWidth) {
            val maxAllowed = ((constraints.maxWidth - totalGapPx) / measurables.size).coerceAtLeast(0)
            rawTargetWidth.coerceAtMost(maxAllowed)
        } else {
            rawTargetWidth
        }
        val maxNaturalHeight = measurables.maxOf { it.maxIntrinsicHeight(targetWidth) }
        val targetHeight = maxNaturalHeight.coerceIn(
            constraints.minHeight,
            constraints.maxHeight.coerceAtLeast(constraints.minHeight),
        )
        val childConstraints = Constraints.fixed(targetWidth, targetHeight)
        val placeables = measurables.map { it.measure(childConstraints) }
        val totalWidth = (targetWidth * placeables.size + totalGapPx)
            .coerceIn(constraints.minWidth, constraints.maxWidth.coerceAtLeast(constraints.minWidth))
        layout(totalWidth, targetHeight) {
            var x = 0
            placeables.forEach { placeable ->
                placeable.placeRelative(x, 0)
                x += targetWidth + gapPx
            }
        }
    }
}

@Composable
fun UserProfileDetails(
    user: AuthorInfo,
    formatCount: (Long) -> String,
    onScrollToSection: (UserSection) -> Unit,
    onOpenUserBookmarks: () -> Unit,
    onOpenUserFollowing: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg)) {
        val profile = user.counts
        val comment = user.comment
        if (!comment.isNullOrBlank()) {
            var expanded by rememberSaveable { mutableStateOf(false) }
            var truncated by remember { mutableStateOf(false) }
            val clamped = !expanded
            Text(
                text = comment,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = if (clamped) MAX_COMMENT_LINES else Int.MAX_VALUE,
                overflow = if (clamped) TextOverflow.Ellipsis else TextOverflow.Clip,
                modifier = Modifier
                    .padding(top = Spacing.smPlus)
                    .animateContentSize(),
                onTextLayout = { layout: TextLayoutResult ->
                    if (clamped) truncated = layout.hasVisualOverflow
                },
            )
            if (truncated || expanded) {
                TextButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(if (expanded) Res.string.user_comment_collapse else Res.string.user_comment_expand),
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = Spacing.md),
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            StatMetricItem(
                icon = Icons.Filled.Image,
                value = profile?.illustrations?.let { formatCount(it.toLong()) } ?: "-",
                label = stringResource(Res.string.user_stat_illust),
                accent = SettingAccentViolet,
                modifier = Modifier.weight(1f),
                onClick = { onScrollToSection(UserSection.ILLUST) },
            )
            StatMetricItem(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                value = profile?.novels?.let { formatCount(it.toLong()) } ?: "-",
                label = stringResource(Res.string.user_label_novels),
                accent = SettingAccentTeal,
                modifier = Modifier.weight(1f),
                onClick = { onScrollToSection(UserSection.NOVEL) },
            )
            StatMetricItem(
                icon = Icons.Filled.Favorite,
                value = profile?.bookmarks?.let { formatCount(it.toLong()) } ?: "-",
                label = stringResource(Res.string.user_stat_bookmark),
                accent = SettingAccentPink,
                modifier = Modifier.weight(1f),
                onClick = onOpenUserBookmarks,
            )
            StatMetricItem(
                icon = Icons.Filled.Person,
                value = profile?.following?.let { formatCount(it.toLong()) } ?: "-",
                label = stringResource(Res.string.user_stat_follow),
                accent = SettingAccentBlue,
                modifier = Modifier.weight(1f),
                onClick = onOpenUserFollowing,
            )
        }
    }
}

@Composable
fun UserProfileSkeleton() {
    val color = skeletonPulseColor(label = "userSkeleton")
    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SkeletonBlock(Modifier.size(Sizes.s64), color, AppShapes.circle)
            Column(modifier = Modifier.padding(start = Spacing.md).weight(1f)) {
                SkeletonBlock(Modifier.fillMaxWidth(0.5f).height(18.dp), color, AppShapes.small)
                SkeletonLine(Modifier.padding(top = Spacing.sm).fillMaxWidth(0.3f), color)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                repeat(2) {
                    SkeletonBlock(Modifier.size(68.dp, 38.dp), color, AppShapes.pill)
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.smPlus),
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        ) {
            repeat(4) {
                SkeletonBlock(Modifier.weight(1f).height(48.dp), color, AppShapes.card)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            repeat(4) {
                SkeletonBlock(Modifier.weight(1f).height(44.dp), color, AppShapes.cardSmall)
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(Spacing.smPlus),
        ) {
            repeat(3) {
                SkeletonBlock(Modifier.weight(1f).aspectRatio(3f / 4f), color, AppShapes.card)
            }
        }
    }
}
