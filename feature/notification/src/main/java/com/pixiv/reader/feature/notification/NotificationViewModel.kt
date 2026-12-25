package com.pixiv.reader.feature.notification

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.network.feed.notificationPage
import com.pixiv.reader.core.network.model.InboxItem
import com.pixiv.reader.core.ui.state.PagedState
import kotlinx.coroutines.launch
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class NotificationViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pixivRepository: PixivRepository,
) : ViewModel() {

    private val groupId = savedStateHandle.get<Long>("groupId")
    val groupTitle = groupId?.let { savedStateHandle.get<String>("title").orEmpty() }
    private val generation = pixivRepository.pixivApi.session.snapshot().generation
    val signedIn get() = pixivRepository.pixivApi.session.run { loggedInUid > 0 && snapshot().generation == generation }
    val paged = PagedState<InboxItem>(keySelector = InboxItem::id)

    init {
        if (signedIn) load()
    }

    private suspend fun fetch(cursor: String?) = pixivRepository.pixivApi.let { client ->
        val page = client.api.notificationPage(signedIn, groupId, cursor)
        check(signedIn && client === pixivRepository.pixivApi)
        page
    }

    fun load() {
        viewModelScope.launch {
            paged.loadInitial(
                fetch = { fetch(null) },
                fetchNext = ::fetch,
            )
        }
    }

    fun loadMore() {
        viewModelScope.launch { paged.loadMore() }
    }
}
