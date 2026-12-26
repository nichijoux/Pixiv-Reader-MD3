package com.pixiv.reader.core.detail.state

import com.pixiv.reader.shared.userPage
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.common.model.UserPages
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class UserListViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pixivRepository: PixivRepository,
) : ViewModel() {

    val pages = UserPages(
        viewModelScope, savedStateHandle.get<Long>("userId") ?: savedStateHandle.get<Long>("illustId") ?: 0L,
        pixivRepository.pixivApi.session.loggedInUid, UserEntry::work,
        fetch = pixivRepository.catalog::userPage,
    )
}
