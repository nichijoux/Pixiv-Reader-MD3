package com.pixiv.reader.shared.library

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import com.pixiv.reader.shared.design.TabletText as Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.network.session.NetworkForm
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.user.ui.MeNetworkLayout
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

internal fun Preferences.networkForm() = NetworkForm(
    imageHost = mirror,
    proxyMode = when {
        proxyHost.isBlank() -> "system"
        socks -> "socks"
        else -> "http"
    },
    proxyHost = proxyHost,
    proxyPort = proxyPort.takeIf { it > 0 }?.toString().orEmpty(),
)

private fun NetworkForm.applyTo(prefs: Preferences): Preferences {
    require(!usesExplicitProxy || proxyHost.isNotBlank())
    return prefs.copy(
        proxyHost = if (usesExplicitProxy) proxyHost.trim() else "",
        proxyPort = if (usesExplicitProxy) proxyPort.toInt() else 0,
        socks = proxyMode == "socks",
        mirror = imageHost.trim().lowercase(),
    )
}

@Composable
internal fun NetworkPanel(
    saved: Preferences,
    fromLogin: Boolean,
    onOffline: (() -> Unit)?,
    padding: PaddingValues,
    draft: NetworkForm,
    edit: (NetworkForm) -> Unit,
) {
    val app = LocalApp.current
    var callback by remember { mutableStateOf(false) }
    if (callback) CallbackDialog { callback = false }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding)) {
        if (fromLogin) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                TextButton(enabled = !app.signingIn, onClick = { callback = true }) {
                    Text(stringResource(Res.string.desktop_callback))
                }
                if (onOffline != null) TextButton(enabled = !app.signingIn, onClick = onOffline) {
                    Text(stringResource(Res.string.desktop_local))
                }
            }
        }
        MeNetworkLayout(
            initial = saved.networkForm(),
            draft = draft,
            onDraftChange = edit,
            save = { value ->
                app.actions.validateNetwork(value.applyTo(saved))
                app.changePreferences(value::applyTo)
                edit(value.applyTo(saved).networkForm())
            },
            probe = { app.actions.probe(it.applyTo(saved)) },
        )
        TextButton(onClick = {
            app.runTask {
                app.message(if (app.actions.enableProtocol()) Res.string.desktop_registered else Res.string.desktop_manual)
            }
        }) { Text(stringResource(Res.string.desktop_register)) }
    }
}
