package com.pixiv.reader.feature.discover.state

import android.net.Uri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.network.search.SauceNaoClient
import com.pixiv.reader.feature.discover.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class ReverseSearchViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val sauceNaoClient: SauceNaoClient,
    private val userPreferences: UserPreferences,
) : MessageViewModel() {

    private val initialUri: String? = savedStateHandle.get<String>("uri")?.takeIf { it.isNotBlank() }

    private val session = ReverseSearchSession<Uri>(viewModelScope)
    val state = session.state

    val apiKey: StateFlow<String> = userPreferences.saucenaoApiKey
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), "")

    init {
        initialUri?.let { raw ->
            runCatching { Uri.parse(raw) }.getOrNull()?.let(::searchImage)
        }
    }

    fun searchImage(uri: Uri) = session.submit(uri) { image ->
        val key = userPreferences.saucenaoApiKey.first()
        sauceNaoClient.searchByUri(image, key)
    }

    fun retry() {
        state.value.selected?.let(::searchImage)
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
}
