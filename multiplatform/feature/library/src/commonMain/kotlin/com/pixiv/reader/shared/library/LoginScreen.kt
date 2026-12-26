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
    app.login.LoginForm(
        appIcon = tabletAppIcon(),
        errorText = { stringResource(it) },
        savedAccounts = session.accounts.map { it.uid to it.name },
        onNetwork = onNetwork,
        onClose = onClose,
        onSwitch = { uid -> app.signIn { app.accounts.activate(uid) } },
        onToken = { token ->
            app.accounts.loginWithToken(token)
            null
        },
        onAuthorize = { create ->
            app.accounts.authorize(create)
            null
        },
        warning = if (!session.persistent) stringResource(Res.string.desktop_memory) else null,
    )
}
