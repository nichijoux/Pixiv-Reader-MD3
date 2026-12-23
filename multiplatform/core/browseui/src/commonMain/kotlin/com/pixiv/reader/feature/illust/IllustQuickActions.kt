package com.pixiv.reader.feature.illust

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.automirrored.filled.Label
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.shared.design.ReverseSearchMenu as ReverseSearchMenuItems
import com.pixiv.reader.core.ui.theme.Spacing
import kotlin.math.roundToInt
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

fun illustPageSliderRange(pageCount: Int, isAnimated: Boolean): IntRange? =
    if (pageCount > 1 && !isAnimated) 1..pageCount else null

@Composable
internal fun IllustQuickActions(
    pageCount: Int,
    currentPage: Int,
    isAnimated: Boolean,
    reverseImageUrl: String?,
    enabled: Boolean,
    onSelectPage: (Int) -> Unit,
    onOpenBookmarkSettings: () -> Unit,
    onDownload: (UgoiraExportFormat) -> Unit,
    onDismiss: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = Spacing.xs)) {
        val pageRange = illustPageSliderRange(pageCount, isAnimated)
        if (pageRange != null) {
            val page = (currentPage + 1).coerceIn(pageRange)
            Column(Modifier.fillMaxWidth().padding(horizontal = Spacing.lg, vertical = Spacing.xs)) {
                Text(
                    stringResource(Res.string.illust_page_selector_progress, page, pageCount),
                    style = MaterialTheme.typography.labelLarge,
                )
                val label = stringResource(Res.string.illust_page_selector)
                Slider(
                    value = page.toFloat(),
                    valueRange = pageRange.first.toFloat()..pageRange.last.toFloat(),
                    steps = pageCount - 2,
                    enabled = enabled,
                    onValueChange = { onSelectPage(it.roundToInt() - 1) },
                    modifier = Modifier.semantics { contentDescription = label },
                )
            }
            HorizontalDivider()
        }
        IllustBookmarkSettingsMenuItem(enabled) {
            onDismiss()
            onOpenBookmarkSettings()
        }
        IllustDownloadMenuItems(isAnimated, enabled, onDismiss, onDownload)
        ReverseSearchMenuItems(imageUrl = reverseImageUrl, onDismiss = onDismiss, enabled = enabled)
    }
}

@Composable
internal fun IllustDownloadMenuItems(
    isAnimated: Boolean,
    enabled: Boolean,
    onDismiss: () -> Unit,
    onDownload: (UgoiraExportFormat) -> Unit,
) {
    DropdownMenuItem(
        text = {
            Text(stringResource(if (isAnimated) Res.string.illust_menu_export_mp4 else Res.string.illust_menu_download_original))
        },
        leadingIcon = { Icon(if (isAnimated) Icons.Filled.Videocam else Icons.Filled.Download, null) },
        enabled = enabled,
        onClick = {
            onDismiss()
            onDownload(UgoiraExportFormat.MP4)
        },
    )
    if (isAnimated) {
        DropdownMenuItem(
            text = { Text(stringResource(Res.string.illust_menu_export_gif)) },
            leadingIcon = { Icon(Icons.Filled.Gif, null) },
            enabled = enabled,
            onClick = {
                onDismiss()
                onDownload(UgoiraExportFormat.GIF)
            },
        )
    }
}

@Composable
internal fun IllustBookmarkSettingsMenuItem(enabled: Boolean, onOpen: () -> Unit) {
    DropdownMenuItem(
        text = { Text(stringResource(Res.string.bookmark_edit_title)) },
        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Label, null) },
        enabled = enabled,
        onClick = onOpen,
    )
}
