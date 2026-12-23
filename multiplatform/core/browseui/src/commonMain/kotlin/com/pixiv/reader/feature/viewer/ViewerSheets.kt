package com.pixiv.reader.feature.viewer

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Gif
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.pixiv.reader.core.network.download.UgoiraExportFormat
import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.core.ui.component.feedback.PixivHaptics
import com.pixiv.reader.core.ui.component.feedback.rememberHapticCue
import com.pixiv.reader.core.ui.component.input.AccentIconBadge
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PixivBottomSheet
import com.pixiv.reader.core.ui.component.input.PixivSheetHeader
import com.pixiv.reader.core.ui.component.input.pressScale
import com.pixiv.reader.core.ui.theme.AppShapes
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.design.localizedString as stringResource
import com.pixiv.reader.shared.resources.*

@Composable
fun WallpaperConfirmDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = stringResource(Res.string.viewer_wallpaper_confirm_title),
        message = stringResource(Res.string.viewer_wallpaper_confirm_message),
        confirmText = stringResource(Res.string.viewer_cd_set_wallpaper),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        variant = ConfirmDialogVariant.NEUTRAL,
    )
}

@Composable
fun GifExportSheet(
    onDismiss: () -> Unit,
    onExport: (UgoiraExportFormat) -> Unit,
    onOriginal: (() -> Unit)? = null,
) {
    PixivBottomSheet(
        onDismissRequest = onDismiss,
        skipPartiallyExpanded = false,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = Spacing.lgPlus)
                .padding(bottom = Spacing.lgPlus),
            verticalArrangement = Arrangement.spacedBy(Spacing.xs),
        ) {
            PixivSheetHeader(
                title = stringResource(Res.string.viewer_gif_export_title),
                icon = Icons.Filled.Gif,
                accent = SettingAccentViolet,
            )
            GIF_EXPORT_OPTIONS.forEach { opt ->
                GifExportOption(
                    icon = opt.icon,
                    accent = opt.accent,
                    title = stringResource(opt.titleRes),
                    subtitle = stringResource(opt.descRes),
                ) {
                    onDismiss()
                    onExport(opt.format)
                }
            }
            if (onOriginal != null) {
                GifExportOption(
                    icon = Icons.Filled.Download,
                    accent = SettingAccentBlue,
                    title = stringResource(Res.string.viewer_menu_download_original),
                    subtitle = null,
                ) {
                    onDismiss()
                    onOriginal()
                }
            }
        }
    }
}

private data class GifExportOptionSpec(
    val format: UgoiraExportFormat,
    val icon: ImageVector,
    val accent: Color,
    val titleRes: UiStringId,
    val descRes: UiStringId,
)

private val GIF_EXPORT_OPTIONS = listOf(
    GifExportOptionSpec(UgoiraExportFormat.GIF, Icons.Filled.Gif, SettingAccentViolet, Res.string.viewer_gif_export_gif, Res.string.viewer_gif_export_gif_desc),
    GifExportOptionSpec(UgoiraExportFormat.MP4, Icons.Filled.Videocam, SettingAccentBlue, Res.string.viewer_gif_export_mp4, Res.string.viewer_gif_export_mp4_desc),
    GifExportOptionSpec(UgoiraExportFormat.ZIP, Icons.Filled.FolderZip, SettingAccentTeal, Res.string.viewer_gif_export_zip, Res.string.viewer_gif_export_zip_desc),
)

@Composable
private fun GifExportOption(
    icon: ImageVector,
    accent: Color,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
) {
    val haptic = rememberHapticCue()
    val interaction = remember { MutableInteractionSource() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .pressScale(interaction)
            .clip(AppShapes.card)
            .clickable(
                interactionSource = interaction,
                indication = LocalIndication.current,
            ) {
                haptic(PixivHaptics.HapticCue.SELECT)
                onClick()
            }
            .padding(horizontal = Spacing.sm, vertical = Spacing.smPlus),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        AccentIconBadge(
            icon = icon,
            accent = accent,
            size = Sizes.s40,
            cornerRadius = 12.dp,
            iconSize = Sizes.s20,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            if (subtitle != null) Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
