package com.pixiv.reader.feature.fanbox.state

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.FanboxCreator
import com.pixiv.api.model.FanboxPost
import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.loadFailureMessage
import com.pixiv.reader.core.network.fanbox.FanboxRepository
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import dagger.hilt.android.lifecycle.HiltViewModel
import java.io.IOException
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import retrofit2.HttpException

/** 推荐创作者无游标，故用独立三态而不用 [PagedState]。 */
typealias FanboxCreatorsState = LoadState<List<FanboxCreator>>

/**
 * FANBOX 认证走 cookie：`FANBOXSESSID` 缺失或失效时 post.listHome 返回 401，
 * 在 fetch 内识别并置 [sessionExpired]，由 UI 换登录引导替代普通错误态。
 */
@HiltViewModel
class FanboxHomeViewModel @Inject constructor(
    private val fanboxRepository: FanboxRepository,
) : MessageViewModel() {

    val postsPaged = PagedState<FanboxPost>(keySelector = { it.id })

    private val _postsRefreshing = MutableStateFlow(false)
    val postsRefreshing: StateFlow<Boolean> = _postsRefreshing.asStateFlow()

    private val _creators = MutableStateFlow<FanboxCreatorsState>(LoadState.Loading)
    val creators: StateFlow<FanboxCreatorsState> = _creators.asStateFlow()

    private val _creatorsRefreshing = MutableStateFlow(false)
    val creatorsRefreshing: StateFlow<Boolean> = _creatorsRefreshing.asStateFlow()

    private var postsJob: Job? = null
    private var creatorsJob: Job? = null

    /** 需要登录或会话已过期（401）——true 时 UI 以登录引导替代普通错误态。 */
    private val _sessionExpired = MutableStateFlow(false)
    val sessionExpired: StateFlow<Boolean> = _sessionExpired.asStateFlow()

    init {
        loadPosts()
        loadCreators()
    }

    private fun loadPosts(refresh: Boolean = false) {
        if (refresh && (_postsRefreshing.value || postsPaged.isLoading.value)) return
        postsJob?.cancel()
        _postsRefreshing.value = refresh
        postsJob = viewModelScope.launch {
            try {
                // 刷新失败仍允许沿旧游标继续翻页。
                postsPaged.refreshPreserving(
                    fetch = { guardSession { fanboxRepository.api.postListHome().body ?: throw IOException() } },
                    fetchNext = { url ->
                        guardSession { fanboxRepository.api.postListHomeByUrl(url).body ?: throw IOException() }
                    },
                ).onFailure {
                    if (isActive && !_sessionExpired.value && postsPaged.items.value.isNotEmpty()) {
                        trySendMessage(UiMessage(CoreR.string.core_msg_refresh_failed, type = MessageType.ERROR))
                    }
                }
            } finally {
                if (isActive) _postsRefreshing.value = false
            }
        }
    }

    fun refreshPosts() = loadPosts(refresh = true)

    fun loadMorePosts() {
        if (postsJob?.isActive == true) return
        postsJob = viewModelScope.launch { postsPaged.loadMore() }
    }

    fun loadCreators(isRefresh: Boolean = false) {
        if (creatorsJob?.isActive == true) return
        val keepContent = isRefresh && _creators.value is LoadState.Content
        if (keepContent) {
            _creatorsRefreshing.value = true
        } else {
            _creators.value = LoadState.Loading
        }
        creatorsJob = viewModelScope.launch {
            try {
                val body = fanboxRepository.api.creatorListRecommended().body ?: throw IOException()
                _creators.value = LoadState.Content(body.creators.orEmpty().distinctBy { it.creatorId ?: it.user?.userId ?: it })
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (!keepContent) _creators.value = LoadState.Error(null)
                trySendMessage(
                    loadFailureMessage(
                        e,
                        CoreR.string.core_illust_load_failed_reason,
                        CoreR.string.core_illust_load_failed,
                    ),
                )
            } finally {
                _creatorsRefreshing.value = false
            }
        }
    }

    /** 登录返回后由此恢复：过期态一并复位。 */
    fun retry() {
        _sessionExpired.value = false
        postsPaged.reset()
        loadPosts()
        if (_creators.value is LoadState.Error) loadCreators()
    }

    /** 401 时仅切全屏引导态，不再叠加右上角通知造成双重报错。 */
    private suspend fun <T> guardSession(block: suspend () -> T): T = try {
        block()
    } catch (e: HttpException) {
        currentCoroutineContext().ensureActive()
        if (e.code() == 401) {
            _sessionExpired.value = true
        }
        throw e
    }
}
