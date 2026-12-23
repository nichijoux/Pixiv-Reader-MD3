package com.pixiv.reader.shared.library

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.feature.auth.LoginLayout
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun LoginScreen(onNetwork: () -> Unit, onClose: (() -> Unit)? = null) {
    val app = LocalApp.current
    val session by app.accounts.state.collectAsState()
    LoginLayout(
        appIcon = tabletAppIcon(),
        isLoading = app.signingIn,
        errorText = app.signInError?.let { stringResource(it) },
        savedAccounts = session.accounts.map { it.uid to it.name },
        onNetwork = onNetwork,
        onClose = onClose,
        onSwitch = { uid -> app.signIn { app.accounts.activate(uid) } },
        onToken = { token -> app.signIn { app.accounts.loginWithToken(token) } },
        onLogin = { app.signIn { app.accounts.authorize() } },
        onRegister = { app.signIn { app.accounts.authorize(create = true) } },
        onDismissError = app::clearSignInError,
        warning = if (!session.persistent) stringResource(Res.string.desktop_memory) else null,
    )
}

@Composable
internal fun CallbackDialog(dismiss: () -> Unit) {
    val app = LocalApp.current
    var token by remember { mutableStateOf("") }
    ConfirmDialog(
        title = stringResource(Res.string.desktop_callback),
        variant = ConfirmDialogVariant.WARNING,
        confirmText = stringResource(Res.string.auth_login_button),
        dismissText = stringResource(Res.string.auth_cancel),
        confirmEnabled = token.isNotBlank() && !app.signingIn,
        onConfirm = {
            val link = token.trim()
            token = ""
            dismiss()
            app.back()
            app.signIn { app.accounts.completeAuthorization(link) }
        },
        onDismiss = dismiss,
        bodyContent = {
            PixivTextField(
                value = token,
                onValueChange = { token = it },
                label = "pixiv://account/login",
                supportingText = stringResource(Res.string.desktop_callback_hint),
                isPassword = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}
