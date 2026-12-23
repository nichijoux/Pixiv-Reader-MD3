package com.pixiv.reader.feature.user.ui

import androidx.compose.runtime.Composable
import com.pixiv.reader.core.network.session.NetworkForm
import com.pixiv.reader.core.network.session.NetworkSettings

@Composable
internal fun MeNetworkSection(
    initial: NetworkSettings,
    draft: NetworkSettings,
    onDraftChange: (NetworkSettings) -> Unit,
    save: (NetworkSettings) -> Unit,
) {
    MeNetworkLayout(
        initial = initial.form(),
        draft = draft.form(),
        onDraftChange = { onDraftChange(it.settings()) },
        save = { save(it.settings()) },
        probe = { it.settings().probeTargets() },
    )
}

private fun NetworkSettings.form() = NetworkForm(imageHost, proxyMode, proxyHost, proxyPort)

private fun NetworkForm.settings() = NetworkSettings(imageHost, proxyMode, proxyHost, proxyPort)
