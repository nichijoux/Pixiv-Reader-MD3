package com.pixiv.reader.feature.auth

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.pixiv.api.model.User
import com.pixiv.reader.core.ui.component.rememberApplicationIcon

@Composable
fun LoginScreen(
    onNetwork: () -> Unit,
    onClose: (() -> Unit)?,
    savedAccounts: List<User>,
    onSwitch: (Long) -> Unit,
    onToken: (String) -> Unit,
    uiState: AuthUiState,
    onLogin: () -> Unit,
    onRegister: () -> Unit,
    onDismissError: () -> Unit,
) {
    val error = (uiState as? AuthUiState.Error)?.message
    LoginForm(
        appIcon = rememberApplicationIcon(),
        isLoading = uiState is AuthUiState.Loading,
        errorText = error?.let { stringResource(it.res, *it.args.toTypedArray()) },
        savedAccounts = savedAccounts.map { it.id to it.name.orEmpty() },
        onNetwork = onNetwork,
        onClose = onClose,
        onSwitch = onSwitch,
        onToken = onToken,
        onLogin = onLogin,
        onRegister = onRegister,
        onDismissError = onDismissError,
    )
}
