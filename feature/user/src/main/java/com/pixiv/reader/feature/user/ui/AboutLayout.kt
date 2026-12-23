package com.pixiv.reader.feature.user.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.NewReleases
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Sizes
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.feature.user.R

/** 须与 git remote / CI 发布仓库保持一致。 */
internal const val OPEN_SOURCE_URL = "https://github.com/nichijoux/Pixiv-Reader-MD3"

private val OPEN_SOURCE_URL_DISPLAY = OPEN_SOURCE_URL.removePrefix("https://")

/** 许可证文本直链（GPL-2.0）。 */
private const val OPEN_SOURCE_LICENSE_URL =
    "https://github.com/nichijoux/Pixiv-Reader-MD3/blob/main/LICENSE"

@Composable
internal fun AboutLayout(
    versionName: String,
    appIcon: Painter?,
    onReplayTour: (() -> Unit)?,
    onOpenChangelog: () -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenDisclaimer: () -> Unit,
    onOpenLink: (String) -> Unit,
    updateSettings: @Composable () -> Unit = {},
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        MeGroupCard {
            Column(modifier = Modifier.fillMaxWidth().padding(Spacing.lg)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (appIcon != null) Image(
                        painter = appIcon,
                        contentDescription = null,
                        modifier = Modifier.size(Sizes.s40),
                    )
                    Column(modifier = Modifier.padding(start = Spacing.md)) {
                        Text(
                            text = "Pixiv Reader",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = stringResource(R.string.me_version, versionName),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.me_about_description),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = Spacing.smPlus),
                )
            }
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(R.string.me_settings_group_updates_guide),
            icon = Icons.Filled.SystemUpdate,
            accent = SettingAccentGreen,
        )
        MeGroupCard {
            updateSettings()
            MeRow(
                icon = Icons.Filled.SystemUpdate,
                title = stringResource(R.string.me_check_update),
                accent = SettingAccentViolet,
                trailing = { MeArrowTrailing() },
                onClick = onCheckUpdate,
            )
            MeRow(
                icon = Icons.Filled.NewReleases,
                title = stringResource(R.string.me_changelog),
                subtitle = stringResource(R.string.me_changelog_desc),
                accent = SettingAccentGreen,
                trailing = { MeArrowTrailing() },
                onClick = onOpenChangelog,
            )
            if (onReplayTour != null) MeRow(
                icon = Icons.Filled.Explore,
                title = stringResource(R.string.me_replay_tour),
                subtitle = stringResource(R.string.me_replay_tour_desc),
                accent = SettingAccentAmber,
                trailing = { MeArrowTrailing() },
                onClick = onReplayTour,
            )
        }

        SectionSpacer()
        SectionTitle(
            text = stringResource(R.string.me_settings_group_open_source),
            icon = Icons.Filled.Code,
            accent = SettingAccentBlue,
        )
        MeGroupCard {
            MeRow(
                icon = Icons.AutoMirrored.Filled.OpenInNew,
                title = stringResource(R.string.me_open_source_repo),
                subtitle = OPEN_SOURCE_URL_DISPLAY,
                subtitleMaxLines = 1,
                accent = SettingAccentBlue,
                trailing = {
                    MeArrowTrailing(Icons.AutoMirrored.Filled.OpenInNew)
                },
                onClick = { onOpenLink(OPEN_SOURCE_URL) },
            )
            MeRow(
                icon = Icons.Filled.Code,
                title = stringResource(R.string.me_open_source_license),
                subtitle = stringResource(R.string.me_open_source_license_desc),
                accent = SettingAccentTeal,
                trailing = {
                    MeArrowTrailing(Icons.AutoMirrored.Filled.OpenInNew)
                },
                onClick = { onOpenLink(OPEN_SOURCE_LICENSE_URL) },
            )
            MeRow(
                icon = Icons.Filled.Shield,
                title = stringResource(R.string.me_disclaimer),
                subtitle = stringResource(R.string.me_disclaimer_desc),
                accent = SettingAccentAmber,
                trailing = { MeArrowTrailing() },
                onClick = onOpenDisclaimer,
            )
        }
    }
}
