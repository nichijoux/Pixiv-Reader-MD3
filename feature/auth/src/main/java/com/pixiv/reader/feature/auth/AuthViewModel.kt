package com.pixiv.reader.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.auth.PixivAuthResult
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.network.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface AuthUiState {
    data object Idle : AuthUiState

    data object Loading : AuthUiState

    data class Error(val message: UiMessage) : AuthUiState
}

sealed interface AuthEvent {
    data class OpenLoginPage(val url: String) : AuthEvent
    data object LoginSuccess : AuthEvent
}

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
) : ViewModel() {

    private val initialUid = sessionRepository.activeUid.value
    val savedAccounts = if (initialUid == 0L) sessionRepository.otherAccounts() else emptyList()

    fun switchAccount(uid: Long) {
        if (_uiState.value !is AuthUiState.Loading) sessionRepository.switchAccount(uid)
    }

    fun loginWithToken(token: String) {
        if (token.isBlank() || _uiState.value is AuthUiState.Loading) return
        _uiState.value = AuthUiState.Loading
        viewModelScope.launch {
            handleResult(sessionRepository.loginWithRefreshToken(token), tokenLogin = true)
        }
    }

    private val _uiState = MutableStateFlow<AuthUiState>(AuthUiState.Idle)
    val uiState: StateFlow<AuthUiState> = _uiState.asStateFlow()

    private val _events = Channel<AuthEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            sessionRepository.loginCallbacks.collect {
                _uiState.value = AuthUiState.Loading
                handleResult(sessionRepository.processLogin(), tokenLogin = false)
            }
        }
    }

    fun startLogin() = openLoginPage(sessionRepository::buildLoginUrl)

    fun startProvisionalAccount() = openLoginPage(sessionRepository::buildProvisionalAccountUrl)

    private fun openLoginPage(buildUrl: () -> String) {
        if (_uiState.value is AuthUiState.Loading) return
        viewModelScope.launch {
            _uiState.value = AuthUiState.Loading
            val url = buildUrl()
            _uiState.value = AuthUiState.Idle
            _events.send(AuthEvent.OpenLoginPage(url))
        }
    }

    fun dismissError() {
        if (_uiState.value is AuthUiState.Error) {
            _uiState.value = AuthUiState.Idle
        }
    }

    fun browserUnavailable() {
        sessionRepository.cancelLogin()
        _uiState.value = AuthUiState.Error(UiMessage(R.string.auth_error_browser))
    }

    private suspend fun handleResult(result: PixivAuthResult?, tokenLogin: Boolean) {
        when (result) {
            null -> _uiState.value = AuthUiState.Idle
            PixivAuthResult.Failure.Denied ->
                _uiState.value = AuthUiState.Error(UiMessage(R.string.auth_error_denied))
            is PixivAuthResult.Success -> {
                _uiState.value = AuthUiState.Idle
                if (initialUid == sessionRepository.activeUid.value) _events.send(AuthEvent.LoginSuccess)
            }
            is PixivAuthResult.Failure.MissingCode ->
                _uiState.value = AuthUiState.Error(UiMessage(R.string.auth_error_missing_code))
            is PixivAuthResult.Failure.MissingVerifier ->
                _uiState.value = AuthUiState.Error(UiMessage(R.string.auth_error_missing_verifier))
            is PixivAuthResult.Failure.ServerRejected ->
                _uiState.value = AuthUiState.Error(
                    if (tokenLogin) UiMessage(R.string.auth_token_rejected)
                    else UiMessage(R.string.auth_error_server_rejected, listOf(result.httpCode, result.message)),
                )
            is PixivAuthResult.Failure.NetworkError ->
                _uiState.value = AuthUiState.Error(UiMessage(R.string.auth_error_network))
        }
    }
}
