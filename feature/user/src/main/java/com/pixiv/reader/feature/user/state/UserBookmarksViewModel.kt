package com.pixiv.reader.feature.user.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.network.paging.PagedState
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

@HiltViewModel
class UserBookmarksViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pixivRepository: PixivRepository,
) : ViewModel() {

    private val userId: Long = savedStateHandle.get<Long>("userId") ?: 0L
    val isSelf: Boolean = userId > 0L && userId == pixivRepository.pixivApi.session.loggedInUid

    private val _restrict = MutableStateFlow("public")
    val restrict: StateFlow<String> = _restrict.asStateFlow()

    val paged = PagedState<Illust>(keySelector = { it.id })

    init {
        load()
    }

    fun selectRestrict(restrict: String) {
        if (!isSelf || _restrict.value == restrict) return
        _restrict.value = restrict
        paged.reset()
        load()
    }

    fun load() {
        val restrict = _restrict.value
        viewModelScope.launch {
            paged.loadInitial(
                fetch = { pixivRepository.api.getUserBookmarkedIllusts(userId, restrict) },
                fetchNext = { pixivRepository.api.getNextIllusts(it) },
            )
        }
    }

    fun loadMore() {
        viewModelScope.launch { paged.loadMore() }
    }
}
