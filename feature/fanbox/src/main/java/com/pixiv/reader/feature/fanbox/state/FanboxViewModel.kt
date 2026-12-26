package com.pixiv.reader.feature.fanbox.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.network.fanbox.FanboxRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@HiltViewModel
class FanboxViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: FanboxRepository,
    filters: Flow<FeedFilter>,
) : MessageViewModel() {
    val session = FanboxSession(
        viewModelScope, repository.catalog, savedStateHandle["postId"], repository.sessionVersion(),
    ) {
        trySendMessage(UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR))
    }

    init {
        viewModelScope.launch { filters.collect(session::bind) }
    }

    fun resume() = session.resume(repository.sessionVersion(), repository.hasSession())
}
