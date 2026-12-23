package com.pixiv.reader.feature.user.ui

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Science
import androidx.compose.material.icons.filled.SystemUpdateAlt
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import com.pixiv.reader.core.common.config.UpdateChannel
import com.pixiv.reader.core.ui.theme.SettingAccentAmber
import com.pixiv.reader.core.ui.theme.SettingAccentGreen
import com.pixiv.reader.feature.user.R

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
    AboutLayout(
        versionName = versionName,
        appIcon = remember(appIcon) { BitmapPainter(appIcon.asImageBitmap()) },
        onReplayTour = onReplayTour,
        onOpenChangelog = onOpenChangelog,
        onCheckUpdate = onCheckUpdate,
        onOpenDisclaimer = onOpenDisclaimer,
        onOpenLink = { url ->
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        },
    ) {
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
    }
}
