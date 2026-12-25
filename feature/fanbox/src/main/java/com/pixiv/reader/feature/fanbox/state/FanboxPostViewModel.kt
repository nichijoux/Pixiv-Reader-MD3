package com.pixiv.reader.feature.fanbox.state

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.network.fanbox.FanboxRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

@HiltViewModel
class FanboxPostViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val fanboxRepository: FanboxRepository,
    filters: Flow<FeedFilter>,
) : ViewModel() {

    /** 全屏路由经 SavedStateHandle 初始化；平板 pane 经 [loadPost] 动态切换。 */
    var postId: String? = savedStateHandle["postId"]
        private set

    val controller = FanboxPostController(viewModelScope, fanboxRepository)
    private var rules: FeedFilter? = null
    private var sessionVersion = fanboxRepository.sessionVersion()

    init {
        viewModelScope.launch {
            filters.collect {
                rules = it
                controller.select(postId, it)
            }
        }
    }

    fun loadPost(newPostId: String?) {
        postId = newPostId
        rules?.let { controller.select(postId, it) }
    }

    fun resume() {
        val version = fanboxRepository.sessionVersion()
        if (version == sessionVersion) return
        sessionVersion = version
        rules?.let { controller.select(postId, it, newSession = true) }
    }
}
