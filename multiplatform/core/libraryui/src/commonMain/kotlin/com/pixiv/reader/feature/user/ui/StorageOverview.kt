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
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.config.ImageCacheLimit
import com.pixiv.reader.core.common.model.StorageUsage
import com.pixiv.reader.core.ui.component.feedback.ErrorBox
import com.pixiv.reader.core.ui.component.feedback.LoadingBox
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.LocalColorStyleEnabled
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentOrange
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.resolveAccent
import com.pixiv.reader.feature.user.data.storageSize
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun StorageOverview(
    state: LoadState<StorageUsage>,
    cacheSize: String,
    imageCacheLimit: ImageCacheLimit,
    onRefresh: () -> Unit,
    onClearCache: () -> Unit,
    onClean: (StorageUsage) -> Unit,
    onSetImageCacheLimit: (ImageCacheLimit) -> Unit,
    refreshing: Boolean = false,
) {
    val usage = (state as? LoadState.Content)?.data
    val busy = state is LoadState.Loading || refreshing
    var activeDialog by remember(usage) { mutableStateOf<StorageDialog?>(null) }

    // 重新扫描或清理开始后立即关闭旧快照的确认框，防止误操作过期数据。
    LaunchedEffect(busy) {
        if (busy) activeDialog = null
    }

    Row(verticalAlignment = Alignment.CenterVertically) {
        SectionTitle(
            text = stringResource(Res.string.storage_title),
            icon = Icons.Filled.Storage,
            accent = SettingAccentTeal,
            modifier = Modifier.weight(1f),
        )
        IconButton(onClick = onRefresh, enabled = !busy) {
            if (refreshing && usage != null) {
                CircularProgressIndicator(
                    modifier = Modifier.size(Sizes.s18),
                    strokeWidth = 2.dp,
                )
            } else {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(Res.string.storage_refresh))
            }
        }
    }
    MeGroupCard {
        when (state) {
            LoadState.Loading -> LoadingBox(Modifier.height(Spacing.lg * 6))
            is LoadState.Error -> ErrorBox(stringResource(Res.string.storage_scan_failed), onRefresh)
            is LoadState.Content -> StorageBreakdown(state.data)
        }

        val displayCacheSize = usage?.let { storageSize(it.cacheBytes) } ?: cacheSize
        val actionColors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
        MeRow(
            icon = Icons.Filled.DeleteSweep,
            title = stringResource(Res.string.me_clear_cache),
            subtitle = stringResource(Res.string.me_cache_size, displayCacheSize),
            subtitleMaxLines = 1,
            accent = SettingAccentAmber,
            trailing = {
                TextButton(
                    onClick = { activeDialog = StorageDialog.CLEAR_CACHE },
                    enabled = !busy,
                    colors = actionColors,
                ) {
                    Text(stringResource(Res.string.me_clear))
                }
            },
            onClick = if (busy) null else {
                { activeDialog = StorageDialog.CLEAR_CACHE }
            },
        )

        val reclaimableBytes = usage?.reclaimable ?: 0L
        val canCleanUnused = !busy && usage != null && reclaimableBytes > 0L
        val unusedSubtitle = when {
            usage != null && reclaimableBytes > 0L ->
                stringResource(Res.string.storage_reclaimable, storageSize(reclaimableBytes))
            usage != null -> stringResource(Res.string.storage_no_unused)
            state is LoadState.Loading -> stringResource(Res.string.me_cache_calculating)
            else -> stringResource(Res.string.storage_scan_failed)
        }
        MeRow(
            icon = Icons.Filled.CleaningServices,
            title = stringResource(Res.string.storage_clean),
            subtitle = unusedSubtitle,
            subtitleMaxLines = 1,
            accent = SettingAccentOrange,
            trailing = {
                TextButton(
                    onClick = { activeDialog = StorageDialog.CLEAR_UNUSED },
                    enabled = canCleanUnused,
                    colors = actionColors,
                ) {
                    Text(stringResource(Res.string.storage_clean_action))
                }
            },
            onClick = if (canCleanUnused) {
                { activeDialog = StorageDialog.CLEAR_UNUSED }
            } else {
                null
            },
        )

        val cacheLimitOptions = listOf(
            ImageCacheLimit.MB_256 to Res.string.me_cache_limit_256mb,
            ImageCacheLimit.MB_512 to Res.string.me_cache_limit_512mb,
            ImageCacheLimit.GB_1 to Res.string.me_cache_limit_1gb,
            ImageCacheLimit.GB_2 to Res.string.me_cache_limit_2gb,
        )
        MeDropdownRow(
            icon = Icons.Filled.Storage,
            title = stringResource(Res.string.me_cache_limit),
            subtitle = stringResource(Res.string.me_cache_limit_desc),
            currentValue = stringResource(cacheLimitOptions.first { it.first == imageCacheLimit }.second),
            options = cacheLimitOptions,
            accent = SettingAccentBlue,
            onSelect = onSetImageCacheLimit,
        )
    }

    when (activeDialog) {
        StorageDialog.CLEAR_CACHE -> ConfirmDialog(
            title = stringResource(Res.string.me_cache_clear_title),
            message = stringResource(Res.string.me_cache_clear_message),
            confirmText = stringResource(Res.string.me_clear),
            onConfirm = {
                activeDialog = null
                onClearCache()
            },
            onDismiss = { activeDialog = null },
        )

        StorageDialog.CLEAR_UNUSED -> usage?.takeIf { it.reclaimable > 0L }?.let { snapshot ->
            val size = storageSize(snapshot.reclaimable)
            ConfirmDialog(
                title = stringResource(Res.string.storage_clean),
                reserveActionSpace = true,
                bodyContent = {
                    Text(
                        text = stringResource(Res.string.storage_confirm, size),
                        modifier = Modifier.verticalScroll(rememberScrollState()),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                },
                confirmText = stringResource(Res.string.storage_clean_action),
                onConfirm = {
                    activeDialog = null
                    onClean(snapshot)
                },
                onDismiss = { activeDialog = null },
            )
        }

        null -> Unit
    }
}

@Composable
private fun StorageBreakdown(usage: StorageUsage) {
    val sections = listOf(
        Triple(Res.string.storage_cache, usage.cache, SettingAccentAmber),
        Triple(Res.string.storage_downloads, usage.downloadBytes, SettingAccentBlue),
        Triple(Res.string.storage_reclaimable_label, usage.reclaimable, SettingAccentOrange),
        Triple(Res.string.storage_app_data, usage.appDataBytes, SettingAccentTeal),
    )
    val colorful = LocalColorStyleEnabled.current
    val colors = sections.mapIndexed { index, (_, _, accent) ->
        resolveAccent(accent).copy(alpha = if (colorful) 1f else 1f - index * 0.22f)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Spacing.lg)
            .padding(top = Spacing.lg, bottom = Spacing.sm),
        verticalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = stringResource(Res.string.storage_total_usage, storageSize(usage.total)),
            style = MaterialTheme.typography.titleLarge,
        )
        Text(
            text = stringResource(Res.string.storage_scope),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = Spacing.xs)
                .height(Spacing.md)
                .clip(AppShapes.pill)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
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

private enum class StorageDialog {
    CLEAR_CACHE,
    CLEAR_UNUSED,
}
