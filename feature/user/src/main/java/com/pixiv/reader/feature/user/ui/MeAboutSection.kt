package com.pixiv.reader.feature.user.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.pixiv.reader.core.common.config.UpdateChannel
import com.pixiv.reader.core.ui.component.rememberApplicationIcon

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
    AboutLayout(
        versionName = versionName,
        appIcon = rememberApplicationIcon(),
        onReplayTour = onReplayTour,
        onOpenChangelog = onOpenChangelog,
        onCheckUpdate = onCheckUpdate,
        onOpenDisclaimer = onOpenDisclaimer,
        onOpenLink = { url ->
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
        },
    ) {
        UpdatePreferences(autoUpdate, updateChannel, onSetAutoUpdate, onSetUpdateChannel)
    }
}
