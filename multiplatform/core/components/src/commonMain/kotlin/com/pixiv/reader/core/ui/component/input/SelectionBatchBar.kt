package com.pixiv.reader.core.ui.component.input

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/**
 * 收藏夹 / 搜索结果多选批量操作条：
 * - 单一动作时单行紧凑展示；
 * - 含两个及以上批量动作（批量收藏 / 编辑标签 / 取消收藏 / 下载）时拆分为「选择状态栏 + 等宽胶囊动作行」，避免窄屏挤压截断。
 */
@Composable
fun SelectionBatchBar(
    selectedCount: Int,
    allSelected: Boolean,
    onToggleSelectAll: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    onDownload: (() -> Unit)? = null,
    onAddBookmarks: (() -> Unit)? = null,
    onEditBookmarks: (() -> Unit)? = null,
    onRemoveBookmarks: (() -> Unit)? = null,
) {
    val haptic = rememberHapticCue()
    val colorScheme = MaterialTheme.colorScheme
    val dark = colorScheme.surface.luminance() < 0.5f
    val actionCount = listOf(onAddBookmarks, onEditBookmarks, onRemoveBookmarks, onDownload).count { it != null }
    val useTwoTier = actionCount >= 2
    val hasSelection = selectedCount > 0

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
        shape = AppShapes.large,
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        if (useTwoTier) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = Spacing.xs,
                            end = Spacing.sm,
                            top = Spacing.xs,
                            bottom = Spacing.xs,
                        ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    IconButton(
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onExit()
                        },
                        modifier = Modifier.size(Sizes.s36),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(Res.string.select_mode_exit),
                            tint = colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(Sizes.s18),
                        )
                    }
                    Text(
                        text = stringResource(Res.string.select_mode_count, selectedCount),
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    SelectAllToggleButton(
                        allSelected = allSelected,
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SELECT)
                            onToggleSelectAll()
                        },
                    )
                }

                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = Spacing.md),
                    thickness = 0.5.dp,
                    color = colorScheme.outlineVariant.copy(alpha = 0.4f),
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Spacing.sm, vertical = Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    if (onAddBookmarks != null) {
                        val favoriteTint = MaterialTheme.extendedColors.favorite
                        SelectionActionPill(
                            icon = Icons.Filled.Favorite,
                            label = stringResource(Res.string.action_bookmark),
                            accessibilityLabel = stringResource(Res.string.select_mode_add_bookmarks),
                            enabled = hasSelection,
                            containerColor = favoriteTint.copy(alpha = if (dark) 0.2f else 0.14f),
                            contentColor = favoriteTint,
                            onClick = {
                                haptic(PixivHaptics.HapticCue.SUCCESS)
                                onAddBookmarks()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (onEditBookmarks != null) {
                        SelectionActionPill(
                            icon = Icons.AutoMirrored.Filled.Label,
                            label = stringResource(Res.string.select_mode_action_edit_tags),
                            accessibilityLabel = stringResource(Res.string.select_mode_edit_bookmarks),
                            enabled = hasSelection,
                            containerColor = colorScheme.surfaceContainerHighest,
                            contentColor = colorScheme.onSurface,
                            onClick = {
                                haptic(PixivHaptics.HapticCue.SELECT)
                                onEditBookmarks()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (onRemoveBookmarks != null) {
                        SelectionActionPill(
                            icon = Icons.Filled.BookmarkRemove,
                            label = stringResource(Res.string.select_mode_action_remove),
                            accessibilityLabel = stringResource(Res.string.select_mode_remove_bookmarks),
                            enabled = hasSelection,
                            containerColor = colorScheme.errorContainer.copy(alpha = if (dark) 0.55f else 0.72f),
                            contentColor = colorScheme.error,
                            onClick = {
                                haptic(PixivHaptics.HapticCue.SELECT)
                                onRemoveBookmarks()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (onDownload != null) {
                        SelectionActionPill(
                            icon = Icons.Filled.Download,
                            label = stringResource(Res.string.action_download),
                            enabled = hasSelection,
                            containerColor = colorScheme.primary,
                            contentColor = colorScheme.onPrimary,
                            onClick = {
                                haptic(PixivHaptics.HapticCue.SUCCESS)
                                onDownload()
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(
                        start = Spacing.xs,
                        end = Spacing.sm,
                        top = Spacing.xs,
                        bottom = Spacing.xs,
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                IconButton(
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onExit()
                    },
                    modifier = Modifier.size(Sizes.s36),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(Res.string.select_mode_exit),
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Sizes.s18),
                    )
                }
                Text(
                    text = stringResource(Res.string.select_mode_count, selectedCount),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                SelectAllToggleButton(
                    allSelected = allSelected,
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onToggleSelectAll()
                    },
                )
                when {
                    onDownload != null -> SelectionActionPill(
                        icon = Icons.Filled.Download,
                        label = stringResource(Res.string.action_download),
                        enabled = hasSelection,
                        containerColor = colorScheme.primary,
                        contentColor = colorScheme.onPrimary,
                        horizontalPadding = Spacing.md,
                        onClick = {
                            haptic(PixivHaptics.HapticCue.SUCCESS)
                            onDownload()
                        },
                    )
                    onAddBookmarks != null -> {
                        val favoriteTint = MaterialTheme.extendedColors.favorite
                        SelectionActionPill(
                            icon = Icons.Filled.Favorite,
                            label = stringResource(Res.string.action_bookmark),
                            accessibilityLabel = stringResource(Res.string.select_mode_add_bookmarks),
                            enabled = hasSelection,
                            containerColor = favoriteTint.copy(alpha = if (dark) 0.22f else 0.15f),
                            contentColor = favoriteTint,
                            horizontalPadding = Spacing.md,
                            onClick = {
                                haptic(PixivHaptics.HapticCue.SUCCESS)
                                onAddBookmarks()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SelectAllToggleButton(
    allSelected: Boolean,
    onClick: () -> Unit,
) {
    TextButton(
        onClick = onClick,
        shape = AppShapes.pill,
        contentPadding = PaddingValues(horizontal = Spacing.smPlus, vertical = 0.dp),
        modifier = Modifier.height(Sizes.s32),
    ) {
        Text(
            text = stringResource(
                if (allSelected) Res.string.select_mode_clear else Res.string.select_mode_all,
            ),
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
private fun SelectionActionPill(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accessibilityLabel: String? = null,
    horizontalPadding: Dp = Spacing.sm,
) {
    val colorScheme = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val resolvedContainer = if (enabled) {
        containerColor
    } else {
        colorScheme.onSurface.copy(alpha = 0.08f)
    }
    val resolvedContent = if (enabled) {
        contentColor
    } else {
        colorScheme.onSurface.copy(alpha = 0.38f)
    }

    Surface(
        onClick = onClick,
        enabled = enabled,
        interactionSource = interaction,
        shape = AppShapes.pill,
        color = resolvedContainer,
        contentColor = resolvedContent,
        modifier = modifier
            .height(Sizes.s36)
            .then(
                if (accessibilityLabel != null) {
                    Modifier.semantics { contentDescription = accessibilityLabel }
                } else {
                    Modifier
                },
            )
            .pressScale(interaction),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = horizontalPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs, Alignment.CenterHorizontally),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = resolvedContent,
                modifier = Modifier.size(Sizes.s16),
            )
            SegmentedButtonLabel(
                text = label,
                color = resolvedContent,
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
