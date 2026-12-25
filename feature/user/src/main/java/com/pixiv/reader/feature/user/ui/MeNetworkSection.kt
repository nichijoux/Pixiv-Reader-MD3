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
        onDraftChange = { onDraftChange(NetworkSettings(it)) },
        save = { save(NetworkSettings(it)) },
        probe = { NetworkSettings(it).probeTargets() },
    )
}
