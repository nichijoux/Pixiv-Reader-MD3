package com.pixiv.reader.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.auth.PixivAuthResult
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.network.session.SessionRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

sealed interface AuthEvent {
    data class OpenLoginPage(val url: String) : AuthEvent
    data object LoginSuccess : AuthEvent
}

@HiltViewModel
class AuthViewModel @Inject constructor(
    private val sessionRepository: SessionRepository,
) : ViewModel() {

    private val initialUid = sessionRepository.activeUid.value
    private val generation = sessionRepository.generation.value
    private fun current() = sessionRepository.activeUid.value == initialUid &&
        sessionRepository.generation.value == generation

    val savedAccounts = if (initialUid == 0L) sessionRepository.otherAccounts() else emptyList()

    val login = LoginSession(viewModelScope, ::current) {
        UiMessage(R.string.auth_error_network)
    }

    fun switchAccount(uid: Long) {
        if (!login.state.value.busy && current()) sessionRepository.switchAccount(uid)
    }

    suspend fun loginWithToken(token: String) =
        handleResult(sessionRepository.loginWithRefreshToken(token), tokenLogin = true)

    private val _events = Channel<AuthEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    init {
        viewModelScope.launch {
            sessionRepository.loginCallbacks.collect {
                login.callback { handleResult(sessionRepository.processLogin(), tokenLogin = false) }
            }
        }
    }

    suspend fun openLoginPage(create: Boolean): UiMessage? {
        val url = if (create) sessionRepository.buildProvisionalAccountUrl() else sessionRepository.buildLoginUrl()
        _events.send(AuthEvent.OpenLoginPage(url))
        return null
    }

    fun browserUnavailable() {
        sessionRepository.cancelLogin()
        login.reject(UiMessage(R.string.auth_error_browser))
    }

    private suspend fun handleResult(result: PixivAuthResult?, tokenLogin: Boolean): UiMessage? = when (result) {
        null -> null
        is PixivAuthResult.Success -> {
            if (initialUid == sessionRepository.activeUid.value) _events.send(AuthEvent.LoginSuccess)
            null
        }
        PixivAuthResult.Failure.Denied -> UiMessage(R.string.auth_error_denied)
        is PixivAuthResult.Failure.MissingCode -> UiMessage(R.string.auth_error_missing_code)
        is PixivAuthResult.Failure.MissingVerifier -> UiMessage(R.string.auth_error_missing_verifier)
        is PixivAuthResult.Failure.ServerRejected -> if (tokenLogin) UiMessage(R.string.auth_token_rejected)
            else UiMessage(R.string.auth_error_server_rejected, listOf(result.httpCode, result.message))
        is PixivAuthResult.Failure.NetworkError -> UiMessage(R.string.auth_error_network)
    }
}
