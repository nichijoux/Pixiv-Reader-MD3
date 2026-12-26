package com.pixiv.reader.feature.auth

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.text.input.KeyboardType
import com.pixiv.reader.core.ui.component.input.ConfirmDialog
import com.pixiv.reader.core.ui.component.input.ConfirmDialogVariant
import com.pixiv.reader.core.ui.component.input.PixivTextField
import com.pixiv.reader.core.ui.component.auth.LoginLabels
import com.pixiv.reader.core.ui.component.auth.LoginLayout
import com.pixiv.reader.shared.resources.*
import com.pixiv.reader.shared.design.localizedString as stringResource

@Composable
fun LoginForm(
    appIcon: Painter?,
    isLoading: Boolean,
    errorText: String?,
    savedAccounts: List<Pair<Long, String>>,
    onNetwork: () -> Unit,
    onClose: (() -> Unit)?,
    onSwitch: (Long) -> Unit,
    onToken: (String) -> Unit,
    onLogin: () -> Unit,
    onRegister: () -> Unit,
    onDismissError: () -> Unit,
    warning: String? = null,
) {
    var showToken by remember { mutableStateOf(false) }
    if (showToken) {
        LoginInputDialog(
            title = stringResource(Res.string.auth_token_title),
            label = "Refresh Token",
            hint = stringResource(Res.string.auth_token_hint),
            isLoading = isLoading,
            onSubmit = onToken,
            onDismiss = { showToken = false },
        )
    }

    LoginLayout(
        labels = LoginLabels(
            tagline = stringResource(Res.string.auth_tagline),
            dismissError = stringResource(Res.string.auth_got_it),
            login = stringResource(Res.string.auth_login_button),
            register = stringResource(Res.string.auth_register_button),
            token = stringResource(Res.string.auth_token_title),
            network = stringResource(Res.string.auth_network),
            cancel = stringResource(Res.string.auth_cancel),
            terms = stringResource(Res.string.auth_terms_hint),
        ),
        appIcon = appIcon,
        isLoading = isLoading,
        errorText = errorText,
        savedAccounts = savedAccounts.map { (id, name) ->
            id to stringResource(Res.string.auth_resume, name, id.toString())
        },
        onNetwork = onNetwork,
        onClose = onClose,
        onSwitch = onSwitch,
        onOpenToken = { showToken = true },
        onLogin = onLogin,
        onRegister = onRegister,
        onDismissError = onDismissError,
        warning = warning,
    )
}

@Composable
fun LoginInputDialog(
    title: String,
    label: String,
    hint: String,
    isLoading: Boolean,
    onSubmit: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var token by remember { mutableStateOf("") }
    ConfirmDialog(
        title = title,
        variant = ConfirmDialogVariant.WARNING,
        confirmText = stringResource(Res.string.auth_login_button),
        dismissText = stringResource(Res.string.auth_cancel),
        confirmEnabled = token.isNotBlank() && !isLoading,
        onConfirm = {
            val value = token.trim()
            token = ""
            onDismiss()
            onSubmit(value)
        },
        onDismiss = onDismiss,
        bodyContent = {
            PixivTextField(
                value = token,
                onValueChange = { token = it },
                label = label,
                supportingText = hint,
                isPassword = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                modifier = Modifier.fillMaxWidth(),
            )
        },
    )
}
