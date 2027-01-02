package com.pixiv.reader.core.ui.component.input

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.extendedColors
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

/** 单个操作与计数同行，多个操作另起一行等宽展示，避免窄屏截断。 */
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
    val actionCount = listOf(onAddBookmarks, onEditBookmarks, onRemoveBookmarks, onDownload).count { it != null }
    val stacked = actionCount >= 2
    val actions: @Composable RowScope.() -> Unit = {
        val dark = colorScheme.surface.luminance() < 0.5f
        @Composable
        fun Action(
            onClick: (() -> Unit)?,
            icon: ImageVector,
            label: UiStringId,
            container: Color,
            content: Color,
            cue: PixivHaptics.HapticCue,
            description: UiStringId? = null,
        ) {
            if (onClick == null) return
            SelectionActionPill(
                icon = icon,
                label = stringResource(label),
                accessibilityLabel = description?.let { stringResource(it) },
                enabled = selectedCount > 0,
                containerColor = container,
                contentColor = content,
                horizontalPadding = if (stacked) Spacing.sm else Spacing.md,
                modifier = if (stacked) Modifier.weight(1f) else Modifier,
                onClick = {
                    haptic(cue)
                    onClick()
                },
            )
        }

        val tint = MaterialTheme.extendedColors.favorite
        val alpha = when {
            stacked && dark -> 0.2f
            stacked -> 0.14f
            dark -> 0.22f
            else -> 0.15f
        }
        Action(
            onAddBookmarks, Icons.Filled.Favorite, Res.string.action_bookmark,
            tint.copy(alpha = alpha), tint, PixivHaptics.HapticCue.SUCCESS,
            Res.string.select_mode_add_bookmarks,
        )
        Action(
            onEditBookmarks, Icons.AutoMirrored.Filled.Label, Res.string.select_mode_action_edit_tags,
            colorScheme.surfaceContainerHighest, colorScheme.onSurface, PixivHaptics.HapticCue.SELECT,
            Res.string.select_mode_edit_bookmarks,
        )
        Action(
            onRemoveBookmarks, Icons.Filled.BookmarkRemove, Res.string.select_mode_action_remove,
            colorScheme.errorContainer.copy(alpha = if (dark) 0.55f else 0.72f),
            colorScheme.error, PixivHaptics.HapticCue.SELECT, Res.string.select_mode_remove_bookmarks,
        )
        Action(
            onDownload, Icons.Filled.Download, Res.string.action_download,
            colorScheme.primary, colorScheme.onPrimary, PixivHaptics.HapticCue.SUCCESS,
        )
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
        shape = AppShapes.large,
        color = colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = Spacing.xs, end = Spacing.sm, top = Spacing.xs, bottom = Spacing.xs),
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
                if (!stacked) actions()
            }
            if (stacked) {
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = Spacing.md),
                    thickness = 0.5.dp,
                    color = colorScheme.outlineVariant.copy(alpha = 0.4f),
                )
                Row(
                    modifier = Modifier.fillMaxWidth().padding(Spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                    content = actions,
                )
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
    modifier: Modifier,
    accessibilityLabel: String?,
    horizontalPadding: Dp,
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
