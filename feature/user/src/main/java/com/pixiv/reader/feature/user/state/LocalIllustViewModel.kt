package com.pixiv.reader.feature.user.state

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.feature.user.data.LocalIllustPages
import com.pixiv.reader.feature.user.data.localIllustPages
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

@HiltViewModel
class LocalIllustViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    @ApplicationContext context: Context,
    downloads: DownloadEntryDao,
) : ViewModel() {
    val illustId = checkNotNull(savedStateHandle.get<Long>("illustId"))
    private val scope = savedStateHandle.get<String>("scopeKey").orEmpty()

    internal val album: StateFlow<LocalIllustPages?> = flow {
        emit(localIllustPages(context.filesDir, downloads.get("illust", illustId, scopeKey = scope)))
    }.catch { failure ->
        if (failure is kotlinx.coroutines.CancellationException) throw failure
        emit(LocalIllustPages())
    }
        .flowOn(Dispatchers.IO)
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)
}
