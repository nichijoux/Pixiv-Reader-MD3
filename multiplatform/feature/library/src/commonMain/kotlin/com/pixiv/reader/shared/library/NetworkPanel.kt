package com.pixiv.reader.shared.library

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import com.pixiv.reader.core.ui.theme.*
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
    if (callback) CallbackDialog { callback = false }
    Column(Modifier.fillMaxWidth()) {
        if (fromLogin) {
            app.signInError?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                TextButton(enabled = !app.signingIn, onClick = { callback = true }) {
                    Text(stringResource(Res.string.desktop_callback))
                }
                if (onOffline != null) TextButton(enabled = !app.signingIn, onClick = onOffline) {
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
