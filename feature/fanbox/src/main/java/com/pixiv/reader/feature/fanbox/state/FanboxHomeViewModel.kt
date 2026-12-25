package com.pixiv.reader.feature.fanbox.state

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.network.fanbox.FanboxHome
import com.pixiv.reader.core.network.fanbox.FanboxRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@HiltViewModel
class FanboxHomeViewModel @Inject constructor(
    private val fanboxRepository: FanboxRepository,
    filters: Flow<FeedFilter>,
) : MessageViewModel() {

    val home = FanboxHome(viewModelScope, fanboxRepository::posts, fanboxRepository::creators) {
        trySendMessage(UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR))
    }
    private var sessionVersion = fanboxRepository.sessionVersion()

    init {
        viewModelScope.launch { filters.collect { home.bind(it) } }
    }

    fun resume() {
        val version = fanboxRepository.sessionVersion()
        if (version != sessionVersion || home.posts.value.expired && fanboxRepository.hasSession()) {
            sessionVersion = version
            home.reloadSession()
        }
    }
}
