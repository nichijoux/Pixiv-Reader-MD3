package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material3.Text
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.restoreNovelCardData
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PillSelectButton
import com.pixiv.reader.core.ui.component.input.PillSelectMenuItem
import com.pixiv.reader.core.ui.component.input.PillSelectSectionHeader
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.resolveAccent

internal enum class DownloadQueueFilter(val labelRes: Int) {
    ALL(R.string.downloads_queue_all),
    ACTIVE(R.string.downloads_queue_active),
    FAILED(R.string.downloads_queue_failed),
    DONE(R.string.downloads_queue_done),
}

internal val DOWNLOAD_TARGET_TYPES = setOf("illust", "ugoira", "novel")

internal data class DownloadListFilter(
    val queue: DownloadQueueFilter,
    val query: String,
    val format: String?,
) {
    val active: Boolean get() = queue != DownloadQueueFilter.ALL || format != null || query.isNotEmpty()

    fun select(entries: List<DownloadEntryEntity>): List<DownloadEntryEntity> {
        if (!active) return entries
        return entries.filter { entry ->
            val matchesStatus = when (queue) {
                DownloadQueueFilter.ALL -> true
                DownloadQueueFilter.ACTIVE -> downloadQueuePriority(entry.status) == 0
                DownloadQueueFilter.FAILED -> entry.status == DownloadEntryEntity.STATUS_FAILED
                DownloadQueueFilter.DONE -> entry.status == DownloadEntryEntity.STATUS_DONE
            }
            matchesStatus && (format == null || entry.format == format) && entry.matchesDownloadQuery(query)
        }
    }
}

internal fun downloadQueuePriority(status: String): Int = when (DownloadStatus.from(status)) {
    DownloadStatus.PENDING, DownloadStatus.DOWNLOADING -> 0
    DownloadStatus.FAILED -> 1
    DownloadStatus.DONE -> 2
}

internal fun availableDownloadFormats(entries: List<DownloadEntryEntity>): List<String> = entries
    .asSequence()
    .map { it.format }
    .distinct()
    .sorted()
    .toList()

internal fun DownloadEntryEntity.matchesDownloadQuery(query: String): Boolean {
    if (query.isEmpty() || title?.contains(query, ignoreCase = true) == true ||
        authorName?.contains(query, ignoreCase = true) == true || authorId?.toString() == query
    ) return true
    if (targetType != "novel" || payloadJson == null) return false
    val card = restoreNovelCardData(payloadJson, fallbackId = targetId, fallbackTitle = title, fallbackCoverUrl = coverUrl)
    return card.title.contains(query, ignoreCase = true) || card.authorName.contains(query, ignoreCase = true)
}

@Composable
private fun formatDisplayLabel(format: String): String =
    formatInfo(format)?.let { stringResource(it.labelRes) }
        ?: format.ifBlank { stringResource(R.string.downloads_format_image) }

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
        contentDescription = stringResource(R.string.downloads_filter_cd),
        modifier = modifier,
    ) { dismiss ->
        PillSelectSectionHeader(stringResource(R.string.downloads_filter_status_label))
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
            PillSelectSectionHeader(stringResource(R.string.downloads_filter_format_label))
            PillSelectMenuItem(
                text = stringResource(R.string.downloads_all_formats),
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
                        text = stringResource(R.string.downloads_filter_reset),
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
                        contentDescription = stringResource(R.string.downloads_search_clear),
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
        title = stringResource(R.string.downloads_search_title),
        confirmText = stringResource(R.string.downloads_search_action),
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
                        text = stringResource(R.string.downloads_search_clear),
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
                placeholder = stringResource(R.string.downloads_search_completed),
                showClear = true,
                focusRequester = focusRequester,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onApply(draft) }),
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}
