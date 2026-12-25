package com.pixiv.reader.feature.user.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.core.network.feed.userArtwork
import com.pixiv.reader.core.ui.state.PagedState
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
    private val list: UserList,
    keySelector: (T) -> Any?,
) : ViewModel() {

    private val userId: Long = savedStateHandle.get<Long>("userId") ?: 0L
    private val viewer = pixivRepository.pixivApi.session.loggedInUid
    val isSelf: Boolean = UserListRequest(list, userId, viewer).canSelectVisibility

    private val _restrict = MutableStateFlow("public")
    val restrict: StateFlow<String> = _restrict.asStateFlow()

    val paged = PagedState(keySelector = keySelector)

    protected abstract suspend fun fetchPage(request: UserListRequest, cursor: String?): Pageable<T>

    fun selectRestrict(restrict: String) {
        if (!isSelf || _restrict.value == restrict || (restrict != "private" && restrict != "public")) return
        _restrict.value = restrict
        paged.reset()
        load()
    }

    fun load() {
        val restrict = _restrict.value
        viewModelScope.launch {
            if (_restrict.value != restrict || !paged.needsInitialLoad()) return@launch
            val request = UserListRequest(list, userId, viewer, restrict == "private")
            paged.loadInitial({ fetchPage(request, null) }, { fetchPage(request, it) })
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
) : UserRestrictedPagedViewModel<Illust>(savedStateHandle, pixivRepository, UserList.BOOKMARKS, keySelector = { it.id }) {

    init {
        load()
    }

    override suspend fun fetchPage(request: UserListRequest, cursor: String?) =
        pixivRepository.api.userArtwork(request, cursor)
}
