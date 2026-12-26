package com.pixiv.reader.feature.comic.state

import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.network.comic.ComicRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class ComicHomeViewModel @Inject constructor(
    comicRepository: ComicRepository,
) : MessageViewModel() {

    val home = ComicHome(viewModelScope, comicRepository.catalog) {
        trySendMessage(UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR))
    }

    init {
        home.start()
    }
}
