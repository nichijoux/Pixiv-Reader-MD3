package com.pixiv.reader.feature.auth

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle

@Composable
fun AuthRoute(
    onNetwork: () -> Unit,
    onClose: (() -> Unit)? = null,
    viewModel: AuthViewModel = hiltViewModel(),
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    // 切换账号由根导航重建返回栈，重复登录当前账号只需关闭添加页。
    val close by rememberUpdatedState(onClose)
    LaunchedEffect(viewModel, context) {
        viewModel.events.collect { event ->
            when (event) {
                is AuthEvent.OpenLoginPage -> if (!openLoginCustomTab(context, event.url)) {
                    viewModel.browserUnavailable()
                }
                AuthEvent.LoginSuccess -> close?.invoke()
            }
        }
    }

    LoginScreen(
        onNetwork = onNetwork,
        onClose = onClose,
        savedAccounts = viewModel.savedAccounts,
        onSwitch = viewModel::switchAccount,
        onToken = viewModel::loginWithToken,
        uiState = uiState,
        onLogin = viewModel::startLogin,
        onRegister = viewModel::startProvisionalAccount,
        onDismissError = viewModel::dismissError,
    )
}
