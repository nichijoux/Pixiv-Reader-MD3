package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.download.downloadFormat
import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PillSelectButton
import com.pixiv.reader.core.ui.component.input.PillSelectMenuItem
import com.pixiv.reader.core.ui.component.input.PillSelectSectionHeader
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

enum class DownloadQueueFilter(val labelRes: UiStringId, val priority: Int?) {
    ALL(Res.string.user_label_all, null),
    ACTIVE(Res.string.downloads_queue_active, 0),
    FAILED(Res.string.downloads_status_failed, 1),
    DONE(Res.string.downloads_queue_done, 2),
}

data class DownloadListFilter(
    val queue: DownloadQueueFilter,
    val query: String,
    val format: String?,
) {
    val active: Boolean get() = queue != DownloadQueueFilter.ALL || format != null || query.isNotEmpty()

    inline fun <T> selectRows(
        entries: List<T>,
        state: (T) -> String,
        rawFormat: (T) -> String,
        matches: (T, String) -> Boolean,
    ): List<T> {
        if (!active) return entries
        val priority = queue.priority
        return entries.filter {
            (priority == null || DownloadStatus.from(state(it)).priority == priority) &&
                (format == null || downloadFormat(rawFormat(it)) == format) &&
                (query.isEmpty() || matches(it, query))
        }
    }
}

@Composable
private fun formatDisplayLabel(format: String): String =
    formatInfo(format)?.let { stringResource(it.labelRes) }
        ?: format.ifBlank { stringResource(Res.string.downloads_format_image) }

@Composable
internal fun DownloadFilterSelect(
    selectedQueue: DownloadQueueFilter,
    onSelectQueue: (DownloadQueueFilter) -> Unit,
    formats: List<String>,
    selectedFormat: String?,
    onSelectFormat: (String?) -> Unit,
    onReset: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    val haptic = rememberHapticCue()
    val colorScheme = MaterialTheme.colorScheme
    val hasActiveFilter = selectedQueue != DownloadQueueFilter.ALL || selectedFormat != null

    val queueLabel = stringResource(selectedQueue.labelRes)
    val formatLabel = selectedFormat?.let { formatDisplayLabel(it) }
    val selectLabel = when {
        selectedQueue == DownloadQueueFilter.ALL && formatLabel != null -> formatLabel
        formatLabel != null -> "$queueLabel · $formatLabel"
        else -> queueLabel
    }

    PillSelectButton(
        label = selectLabel,
        expanded = expanded,
        onExpandedChange = { expanded = it },
        active = hasActiveFilter,
        accent = SettingAccentBlue,
        maxLabelWidth = 132.dp,
        contentDescription = stringResource(Res.string.downloads_filter_cd),
        modifier = modifier,
    ) { dismiss ->
        PillSelectSectionHeader(stringResource(Res.string.downloads_filter_status_label))
        DownloadQueueFilter.entries.forEach { filter ->
            PillSelectMenuItem(
                text = stringResource(filter.labelRes),
                selected = selectedQueue == filter,
                onClick = {
                    onSelectQueue(filter)
                    dismiss()
                },
            )
        }

        if (formats.size >= 2) {
            HorizontalDivider(
                color = colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(vertical = Spacing.xs),
            )
            PillSelectSectionHeader(stringResource(Res.string.downloads_format_label))
            PillSelectMenuItem(
                text = stringResource(Res.string.downloads_all_formats),
                selected = selectedFormat == null,
                onClick = {
                    onSelectFormat(null)
                    dismiss()
                },
            )
            formats.forEach { format ->
                PillSelectMenuItem(
                    text = formatDisplayLabel(format),
                    selected = selectedFormat == format,
                    leadingIcon = formatInfo(format)?.icon ?: Icons.Filled.Image,
                    onClick = {
                        onSelectFormat(format.takeUnless { it == selectedFormat })
                        dismiss()
                    },
                )
            }
        }

        if (hasActiveFilter) {
            HorizontalDivider(
                color = colorScheme.outlineVariant.copy(alpha = 0.5f),
                modifier = Modifier.padding(vertical = Spacing.xs),
            )
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = null,
                        tint = colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(Sizes.s18),
                    )
                },
                text = {
                    Text(
                        text = stringResource(Res.string.downloads_filter_reset),
                        color = colorScheme.onSurfaceVariant,
                    )
                },
                onClick = {
                    haptic(PixivHaptics.HapticCue.SELECT)
                    onReset()
                    dismiss()
                },
            )
        }
    }
}

@Composable
internal fun ActiveDownloadSearchBar(
    query: String,
    onEdit: () -> Unit,
    onClear: () -> Unit,
) {
    val accent = resolveAccent(SettingAccentBlue)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val pillAlpha = if (dark) 0.18f else 0.12f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Surface(
            onClick = onEdit,
            shape = AppShapes.pill,
            color = accent.copy(alpha = pillAlpha),
        ) {
            Row(
                modifier = Modifier.padding(
                    start = Spacing.md,
                    end = Spacing.xs,
                    top = Spacing.xs,
                    bottom = Spacing.xs,
                ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(Sizes.s16),
                )
                Text(
                    text = query,
                    style = MaterialTheme.typography.labelLarge,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 220.dp),
                )
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(Sizes.s24),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = stringResource(Res.string.user_action_clear),
                        tint = accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun DownloadSearchDialog(
    initialQuery: String,
    onApply: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var draft by rememberSaveable(initialQuery) { mutableStateOf(initialQuery) }
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        focusRequester.requestFocus()
    }
    ConfirmDialog(
        title = stringResource(Res.string.downloads_search_title),
        confirmText = stringResource(Res.string.downloads_search_action),
        onConfirm = { onApply(draft) },
        onDismiss = onDismiss,
        variant = ConfirmDialogVariant.WARNING,
        icon = Icons.Filled.Search,
        accent = SettingAccentBlue,
        leadingAction = if (initialQuery.isNotBlank()) {
            {
                TextButton(
                    onClick = onClear,
                    shape = AppShapes.pill,
                ) {
                    Text(
                        text = stringResource(Res.string.user_action_clear),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        } else {
            null
        },
        bodyContent = {
            PixivTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = stringResource(Res.string.downloads_search_completed),
                showClear = true,
                focusRequester = focusRequester,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onApply(draft) }),
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}
