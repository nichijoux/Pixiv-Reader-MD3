package com.pixiv.reader.core.ui.component.input

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BookmarkRemove
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Label
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.ui.R
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing

/** 收藏夹 / 搜索结果多选批量下载顶部操作条。 */
@Composable
fun SelectionBatchBar(
    selectedCount: Int,
    allSelected: Boolean,
    onToggleSelectAll: () -> Unit,
    onDownload: () -> Unit,
    onExit: () -> Unit,
    modifier: Modifier = Modifier,
    onEditBookmarks: (() -> Unit)? = null,
    onRemoveBookmarks: (() -> Unit)? = null,
) {
    val haptic = rememberHapticCue()
    val downloadInteraction = remember { MutableInteractionSource() }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.md, vertical = Spacing.xs),
        shape = AppShapes.large,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.md, vertical = Spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            Text(
                text = stringResource(R.string.select_mode_count, selectedCount),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            TextButton(
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onToggleSelectAll()
                },
                shape = AppShapes.pill,
                contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 0.dp),
            ) {
                Text(
                    text = stringResource(
                        if (allSelected) R.string.select_mode_clear else R.string.select_mode_all,
                    ),
                )
            }
            Spacer(Modifier.weight(1f))
            if (onEditBookmarks != null) {
                IconButton(
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onEditBookmarks()
                    },
                    enabled = selectedCount > 0,
                ) {
                    Icon(
                        imageVector = Icons.Filled.Label,
                        contentDescription = stringResource(R.string.select_mode_edit_bookmarks),
                    )
                }
            }
            if (onRemoveBookmarks != null) {
                IconButton(
                    onClick = {
                        haptic(PixivHaptics.HapticCue.SELECT)
                        onRemoveBookmarks()
                    },
                    enabled = selectedCount > 0,
                ) {
                    Icon(
                        imageVector = Icons.Filled.BookmarkRemove,
                        contentDescription = stringResource(R.string.select_mode_remove_bookmarks),
                        tint = if (selectedCount > 0) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        },
                    )
                }
            }
            TextButton(
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onExit()
                },
                shape = AppShapes.pill,
                contentPadding = PaddingValues(horizontal = Spacing.sm, vertical = 0.dp),
            ) {
                Text(
                    text = stringResource(R.string.select_mode_exit),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Button(
                onClick = {
                    haptic(PixivHaptics.HapticCue.SUCCESS)
                    onDownload()
                },
                enabled = selectedCount > 0,
                interactionSource = downloadInteraction,
                shape = AppShapes.pill,
                contentPadding = PaddingValues(horizontal = Spacing.md, vertical = Spacing.xs),
                modifier = Modifier.pressScale(downloadInteraction),
            ) {
                Icon(
                    imageVector = Icons.Filled.Download,
                    contentDescription = null,
                    modifier = Modifier.size(Sizes.s16),
                )
                Spacer(Modifier.width(Spacing.xs))
                Text(stringResource(R.string.select_mode_download), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}
