package com.pixiv.reader.shared.library

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.theme.*
import com.pixiv.reader.feature.auth.LoginInputDialog
import com.pixiv.reader.shared.*
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.design.TabletText as Text
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun NetworkPanel(
    fromLogin: Boolean,
    onOffline: (() -> Unit)?,
    form: @Composable () -> Unit,
) {
    val app = LocalApp.current
    var callback by remember { mutableStateOf(false) }
    val login by app.login.state.collectAsState()
    if (callback) LoginInputDialog(
        title = stringResource(Res.string.desktop_callback),
        label = "pixiv://account/login",
        hint = stringResource(Res.string.desktop_callback_hint),
        isLoading = login.busy,
        onSubmit = { link -> app.signIn { app.accounts.completeAuthorization(link) } },
        onDismiss = { callback = false },
    )
    Column(Modifier.fillMaxWidth()) {
        if (fromLogin) {
            login.error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                TextButton(enabled = !login.busy, onClick = { callback = true }) {
                    Text(stringResource(Res.string.desktop_callback))
                }
                if (onOffline != null) TextButton(enabled = !login.busy, onClick = onOffline) {
                    Text(stringResource(Res.string.desktop_local))
                }
            }
        }
        form()
        TextButton(onClick = {
            app.runTask {
                app.message(if (app.actions.enableProtocol()) Res.string.desktop_registered else Res.string.desktop_manual)
            }
        }) { Text(stringResource(Res.string.desktop_register)) }
    }
}
