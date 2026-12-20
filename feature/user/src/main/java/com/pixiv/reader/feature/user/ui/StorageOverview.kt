package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.LocalColorStyleEnabled
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.feature.user.data.StorageUsage
import com.pixiv.reader.feature.user.data.storageSize

@Composable
internal fun StorageOverview(
    state: LoadState<StorageUsage>,
    cacheSize: String,
    onRefresh: () -> Unit,
    onClean: (StorageUsage) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(
            text = stringResource(R.string.storage_title),
            icon = Icons.Filled.Storage,
            accent = SettingAccentTeal,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onRefresh, enabled = state !is LoadState.Loading) {
            Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.storage_refresh))
        }
    }
    MeGroupCard {
        when (state) {
            LoadState.Loading -> LoadingBox(Modifier.height(Spacing.lg * 7))
            is LoadState.Error -> ErrorBox(stringResource(R.string.storage_scan_failed), onRefresh)
            is LoadState.Content -> {
                val usage = state.data
                StorageBreakdown(usage, cacheSize)
                val size = storageSize(usage.reclaimable)
                var confirm by remember(usage) { mutableStateOf(false) }
                if (usage.reclaimable > 0L) {
                    MeRow(
                        icon = Icons.Filled.DeleteSweep,
                        title = stringResource(R.string.storage_clean),
                        subtitle = stringResource(R.string.storage_reclaimable, size),
                        accent = SettingAccentOrange,
                        trailing = { MeArrowTrailing() },
                        onClick = { confirm = true },
                    )
                } else {
                    Text(
                        text = stringResource(R.string.storage_no_unused),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
                    )
                }
                if (confirm) {
                    ConfirmDialog(
                        title = stringResource(R.string.storage_clean),
                        reserveActionSpace = true,
                        bodyContent = {
                            Text(
                                text = stringResource(R.string.storage_confirm, size),
                                modifier = Modifier.verticalScroll(rememberScrollState()),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        },
                        confirmText = stringResource(R.string.me_clear),
                        onConfirm = {
                            confirm = false
                            onClean(usage)
                        },
                        onDismiss = { confirm = false },
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageBreakdown(usage: StorageUsage, cacheSize: String) {
    val sections = listOf(
        Triple(R.string.storage_downloads, usage.downloads, SettingAccentBlue),
        Triple(R.string.storage_orphans, usage.orphaned, SettingAccentOrange),
        Triple(R.string.storage_checkpoints, usage.checkpoints, SettingAccentAmber),
        Triple(R.string.storage_databases, usage.databases, SettingAccentTeal),
        Triple(R.string.storage_fonts, usage.fonts, SettingAccentViolet),
        Triple(R.string.storage_other, usage.other, SettingAccentGreen),
    )
    val colorful = LocalColorStyleEnabled.current
    val colors = sections.mapIndexed { index, (_, _, accent) ->
        resolveAccent(accent).copy(alpha = if (colorful) 1f else 1f - index * 0.13f)
    }
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg).padding(top = Spacing.lg),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = stringResource(R.string.storage_user_data, storageSize(usage.total)),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = stringResource(R.string.storage_scope, cacheSize),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.xs)
                .height(Spacing.md).clip(AppShapes.pill).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        ) {
            sections.forEachIndexed { index, (_, bytes) ->
                if (bytes > 0) Box(Modifier.weight(bytes.toFloat()).fillMaxHeight().background(colors[index]))
            }
        }
        sections.forEachIndexed { index, (label, bytes) ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            ) {
                Box(Modifier.size(Spacing.smPlus).background(colors[index], AppShapes.pill))
                Text(stringResource(label), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Text(storageSize(bytes), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
