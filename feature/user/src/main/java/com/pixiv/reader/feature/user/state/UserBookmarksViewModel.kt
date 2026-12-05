package com.pixiv.reader.feature.user.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.network.paging.PagedState
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** 用户收藏 / 关注等支持本人公开/非公开切换的分页 ViewModel 基类。 */
abstract class UserRestrictedPagedViewModel<T>(
    savedStateHandle: SavedStateHandle,
    protected val pixivRepository: PixivRepository,
    keySelector: (T) -> Any?,
) : ViewModel() {

    protected val userId: Long = savedStateHandle.get<Long>("userId") ?: 0L
    val isSelf: Boolean = userId > 0L && userId == pixivRepository.pixivApi.session.loggedInUid

    private val _restrict = MutableStateFlow("public")
    val restrict: StateFlow<String> = _restrict.asStateFlow()

    val paged = PagedState(keySelector = keySelector)

    protected abstract suspend fun fetchPage(restrict: String): Pageable<T>
    protected abstract suspend fun fetchNextPage(nextUrl: String): Pageable<T>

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
                fetch = { fetchPage(restrict) },
                fetchNext = ::fetchNextPage,
            )
        }
    }

    fun loadMore() {
        viewModelScope.launch { paged.loadMore() }
    }
}

@HiltViewModel
class UserBookmarksViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    pixivRepository: PixivRepository,
) : UserRestrictedPagedViewModel<Illust>(savedStateHandle, pixivRepository, keySelector = { it.id }) {

    init {
        load()
    }

    override suspend fun fetchPage(restrict: String) = pixivRepository.api.getUserBookmarkedIllusts(userId, restrict)
    override suspend fun fetchNextPage(nextUrl: String) = pixivRepository.api.getNextIllusts(nextUrl)
}
