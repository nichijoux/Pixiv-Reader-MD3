package com.pixiv.reader.feature.auth

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

sealed interface AuthUiState<out E> {
    data object Idle : AuthUiState<Nothing>
    data object Loading : AuthUiState<Nothing>
    data class Error<E>(val message: E) : AuthUiState<E>

    val busy get() = this === Loading
    val error: E? get() = if (this is Error) message else null
}

class LoginSession<E : Any>(
    private val scope: CoroutineScope,
    private val current: () -> Boolean,
    private val failure: (Exception) -> E?,
) {
    private val mutable = MutableStateFlow<AuthUiState<E>>(AuthUiState.Idle)
    val state = mutable.asStateFlow()

    fun dismissError() {
        val before = state.value
        if (before is AuthUiState.Error) mutable.compareAndSet(before, AuthUiState.Idle)
    }

    fun reject(error: E) {
        if (current()) mutable.value = AuthUiState.Error(error)
    }

    fun submit(block: suspend () -> E?) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { execute(false, block) }
    }

    // 点击可合并，浏览器回调必须等上一次提交释放后再取 verifier。
    suspend fun callback(block: suspend () -> E?) = execute(true, block)

    private suspend fun execute(wait: Boolean, block: suspend () -> E?) {
        while (true) {
            val before = if (wait) state.first { !it.busy } else state.value
            if (!scope.isActive || !current() || before.busy) return
            if (mutable.compareAndSet(before, AuthUiState.Loading)) break
        }
        var result: AuthUiState<E> = AuthUiState.Idle
        try {
            val error = try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failure(e)
            }
            if (error != null && scope.isActive && current()) result = AuthUiState.Error(error)
        } finally {
            mutable.compareAndSet(AuthUiState.Loading, result)
        }
    }
}
