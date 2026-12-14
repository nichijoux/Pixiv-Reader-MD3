package com.pixiv.reader.feature.user.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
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
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import com.pixiv.reader.core.common.config.UpdateChannel
import com.pixiv.reader.core.ui.component.layout.SectionSpacer
import com.pixiv.reader.core.ui.component.layout.SectionTitle
import com.pixiv.reader.feature.user.R
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentBlue
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.core.ui.theme.SettingAccentTeal
import com.pixiv.reader.core.ui.theme.SettingAccentViolet
import com.pixiv.reader.core.ui.theme.Spacing
import com.pixiv.reader.core.ui.theme.Sizes

/** 须与 git remote / CI 发布仓库保持一致。 */
private const val OPEN_SOURCE_URL = "https://github.com/nichijoux/Pixiv-Reader-MD3"

private val OPEN_SOURCE_URL_DISPLAY = OPEN_SOURCE_URL.removePrefix("https://")

/** 许可证文本直链（GPL-2.0）。 */
private const val OPEN_SOURCE_LICENSE_URL =
    "https://github.com/nichijoux/Pixiv-Reader-MD3/blob/main/LICENSE"

private fun drawableToBitmap(drawable: Drawable): Bitmap {
    if (drawable is BitmapDrawable) return drawable.bitmap
    val size = maxOf(drawable.intrinsicWidth, drawable.intrinsicHeight).coerceAtLeast(1)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}

@Composable
internal fun MeAboutSection(
    versionName: String,
    autoUpdate: Boolean,
    updateChannel: UpdateChannel,
    onSetAutoUpdate: (Boolean) -> Unit,
    onSetUpdateChannel: (UpdateChannel) -> Unit,
    onReplayTour: () -> Unit,
    onOpenChangelog: () -> Unit,
    onCheckUpdate: () -> Unit,
    onOpenDisclaimer: () -> Unit = {},
) {
    val context = LocalContext.current
    // feature 模块访问不到 app 资源，运行时经 PackageManager 取真实启动器图标
    val appIcon = remember {
        drawableToBitmap(context.packageManager.getApplicationIcon(context.packageName))
    }
    Column(modifier = Modifier.fillMaxWidth()) {
        MeGroupCard {
            Column(modifier = Modifier.fillMaxWidth().padding(Spacing.lg)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        bitmap = appIcon.asImageBitmap(),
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
            MeSwitchRow(
                icon = Icons.Filled.SystemUpdateAlt,
                title = stringResource(R.string.me_auto_update),
                subtitle = stringResource(R.string.me_auto_update_desc),
                checked = autoUpdate,
                accent = SettingAccentGreen,
                onCheckedChange = onSetAutoUpdate,
            )
            val updateChannels = listOf(
                UpdateChannel.STABLE to R.string.me_update_channel_stable,
                UpdateChannel.PRERELEASE to R.string.me_update_channel_prerelease,
            )
            MeSegmentedRow(
                icon = Icons.Filled.Science,
                title = stringResource(R.string.me_update_channel),
                subtitle = stringResource(
                    if (updateChannel == UpdateChannel.PRERELEASE) {
                        R.string.me_update_channel_prerelease_desc
                    } else {
                        R.string.me_update_channel_stable_desc
                    },
                ),
                selected = updateChannel,
                options = updateChannels,
                accent = SettingAccentAmber,
                onSelect = onSetUpdateChannel,
            )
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
                subtitle = stringResource(R.string.me_changelog_desc, versionName),
                accent = SettingAccentGreen,
                trailing = { MeArrowTrailing() },
                onClick = onOpenChangelog,
            )
            MeRow(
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
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(OPEN_SOURCE_URL)))
                    }
                },
            )
            MeRow(
                icon = Icons.Filled.Code,
                title = stringResource(R.string.me_open_source_license),
                subtitle = stringResource(R.string.me_open_source_license_desc),
                accent = SettingAccentTeal,
                trailing = {
                    MeArrowTrailing(Icons.AutoMirrored.Filled.OpenInNew)
                },
                onClick = {
                    runCatching {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(OPEN_SOURCE_LICENSE_URL)))
                    }
                },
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
