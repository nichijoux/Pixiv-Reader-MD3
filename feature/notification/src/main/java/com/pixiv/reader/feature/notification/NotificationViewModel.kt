package com.pixiv.reader.feature.notification

import com.pixiv.reader.shared.inbox
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class NotificationViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pixivRepository: PixivRepository,
) : ViewModel() {

    private val generation = pixivRepository.pixivApi.session.snapshot().generation
    val scope get() = viewModelScope
    val inbox = pixivRepository.catalog.inbox(
        savedStateHandle["groupId"], savedStateHandle["title"],
        current = {
            pixivRepository.pixivApi.session.run { loggedInUid > 0 && snapshot().generation == generation }
        },
    )
}
