package com.pixiv.reader.shared.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.pixiv.reader.feature.auth.LoginForm
import com.pixiv.reader.shared.design.*
import com.pixiv.reader.shared.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
fun LoginScreen(onNetwork: () -> Unit, onClose: (() -> Unit)? = null) {
    val app = LocalApp.current
    val session by app.accounts.state.collectAsState()
    val login by app.login.state.collectAsState()
    LoginForm(
        appIcon = tabletAppIcon(),
        isLoading = login.busy,
        errorText = login.error?.let { stringResource(it) },
        savedAccounts = session.accounts.map { it.uid to it.name },
        onNetwork = onNetwork,
        onClose = onClose,
        onSwitch = { uid -> app.signIn { app.accounts.activate(uid) } },
        onToken = { token -> app.signIn { app.accounts.loginWithToken(token) } },
        onLogin = { app.signIn { app.accounts.authorize() } },
        onRegister = { app.signIn { app.accounts.authorize(create = true) } },
        onDismissError = app.login::dismissError,
        warning = if (!session.persistent) stringResource(Res.string.desktop_memory) else null,
    )
}
