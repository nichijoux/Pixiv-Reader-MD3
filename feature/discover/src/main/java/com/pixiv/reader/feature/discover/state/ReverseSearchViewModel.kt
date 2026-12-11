package com.pixiv.reader.feature.discover.state

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.message.MessageViewModel
import com.pixiv.reader.core.network.search.SauceNaoApiException
import com.pixiv.reader.core.network.search.SauceNaoClient
import com.pixiv.reader.core.network.search.SauceNaoMatch
import com.pixiv.reader.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ReverseSearchError {
    data object RateLimited : ReverseSearchError
    data object InvalidApiKey : ReverseSearchError
    data object EmptyImage : ReverseSearchError
    data class Generic(val detail: String) : ReverseSearchError
}

@HiltViewModel
class ReverseSearchViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sauceNaoClient: SauceNaoClient,
    private val userPreferences: UserPreferences,
) : MessageViewModel() {

    private val initialUri: String? = savedStateHandle.get<String>("uri")?.takeIf { it.isNotBlank() }

    private val _selectedImageUri = MutableStateFlow(initialUri)
    val selectedImageUri: StateFlow<String?> = _selectedImageUri.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _hasSearched = MutableStateFlow(false)
    val hasSearched: StateFlow<Boolean> = _hasSearched.asStateFlow()

    private val _matches = MutableStateFlow<List<SauceNaoMatch>>(emptyList())
    val matches: StateFlow<List<SauceNaoMatch>> = _matches.asStateFlow()

    private val _error = MutableStateFlow<ReverseSearchError?>(null)
    val error: StateFlow<ReverseSearchError?> = _error.asStateFlow()

    private val _longRemaining = MutableStateFlow<Int?>(null)
    val longRemaining: StateFlow<Int?> = _longRemaining.asStateFlow()

    val apiKey: StateFlow<String> = userPreferences.saucenaoApiKey
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    private var searchJob: Job? = null

    init {
        initialUri?.let { raw ->
            runCatching { Uri.parse(raw) }.getOrNull()?.let(::searchImage)
        }
    }

    fun searchImage(uri: Uri) {
        _selectedImageUri.value = uri.toString()
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            _hasSearched.value = true
            val key = runCatching { userPreferences.saucenaoApiKey.first() }.getOrDefault("")
            val result = sauceNaoClient.searchByUri(uri, apiKey = key.takeIf { it.isNotBlank() })
            result.onSuccess { resp ->
                _matches.value = resp.matches
                _longRemaining.value = resp.longRemaining
            }.onFailure { err ->
                _matches.value = emptyList()
                _error.value = classifyError(err)
            }
            _isLoading.value = false
        }
    }

    fun retry() {
        val raw = _selectedImageUri.value ?: return
        runCatching { Uri.parse(raw) }.getOrNull()?.let(::searchImage)
    }

    fun saveApiKey(rawKey: String) {
        val trimmed = rawKey.trim()
        viewModelScope.launch {
            runCatching { userPreferences.setSaucenaoApiKey(trimmed) }
            sendMessage(
                UiMessage(
                    res = if (trimmed.isEmpty()) R.string.reverse_search_api_key_cleared else R.string.reverse_search_api_key_saved,
                    type = MessageType.SUCCESS,
                ),
            )
        }
    }

    private fun classifyError(err: Throwable): ReverseSearchError = when (err) {
        is SauceNaoApiException -> when {
            err.status == SauceNaoClient.STATUS_EMPTY_IMAGE -> ReverseSearchError.EmptyImage
            err.status == SauceNaoClient.STATUS_RATE_LIMITED || err.status == -2 -> ReverseSearchError.RateLimited
            err.status == SauceNaoClient.STATUS_INVALID_API_KEY || err.status == -1 -> ReverseSearchError.InvalidApiKey
            else -> ReverseSearchError.Generic(err.message)
        }
        else -> ReverseSearchError.Generic(err.message.orEmpty())
    }
}
