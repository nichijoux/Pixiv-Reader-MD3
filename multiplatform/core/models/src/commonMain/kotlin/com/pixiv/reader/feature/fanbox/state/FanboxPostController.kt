package com.pixiv.reader.feature.fanbox.state

import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.network.fanbox.FanboxLoginRequired
import com.pixiv.reader.core.network.fanbox.FanboxSource
import com.pixiv.reader.core.network.fanbox.acceptsFanboxPost
import com.pixiv.reader.core.network.fanbox.fanboxRules
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FanboxContent(
    val id: String? = null,
    val post: FanboxPostState = FanboxPostState.Loading,
    val plans: FanboxPlansState = FanboxPlansState.Idle,
    val comments: FanboxCommentsState = FanboxCommentsState.Loading,
)

class FanboxPostController(private val scope: CoroutineScope, private val source: FanboxSource) {
    private val _state = MutableStateFlow(FanboxContent())
    val state = _state.asStateFlow()
    private var rules: FeedFilter? = null
    private var postJob: Job? = null
    private var plansJob: Job? = null
    private var commentsJob: Job? = null
    private var replies: FanboxCommentsState = FanboxCommentsState.Loading

    fun select(id: String?, filter: FeedFilter, newSession: Boolean = false) {
        val next = filter.fanboxRules()
        if (!newSession && state.value.id == id && rules == next) return
        rules = next
        postJob?.cancel()
        plansJob?.cancel()
        commentsJob?.cancel()
        replies = FanboxCommentsState.Loading
        _state.value = FanboxContent(id)
        if (id.isNullOrBlank()) return
        loadPost(id, next)
        if (state.value.comments != FanboxCommentsState.Locked) {
            loadComments(id)
        }
    }

    // 请求并行，但必须先确认本次访问仍有效且正文可见，才允许发布评论或图片。
    private fun <T> request(fetch: suspend () -> T, publish: (Result<T>) -> Unit): Job = scope.launch {
        val result = try {
            Result.success(fetch())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        ensureActive()
        publish(result)
    }

    private fun loadPost(id: String, filter: FeedFilter) {
        _state.update { it.copy(post = FanboxPostState.Loading) }
        postJob = request({ source.article(id).also { require(it.post.id == id) } }) { result ->
            val article = result.getOrNull()
            if (article == null) {
                if (result.exceptionOrNull() is FanboxLoginRequired) hide(id, FanboxPostState.LoginRequired)
                else _state.update { it.copy(post = FanboxPostState.Error()) }
                return@request
            }
            val post = article.post
            if (!filter.acceptsFanboxPost(post)) {
                hide(id, FanboxPostState.Filtered)
            } else if (post.isRestricted) {
                hide(id, FanboxPostState.Loaded(post.copy(excerpt = null), emptyList()))
                post.creatorId?.takeIf(String::isNotBlank)?.let { loadPlans(it) }
            } else {
                _state.value = FanboxContent(
                    id, FanboxPostState.Loaded(post, article.sections, article.bodyFallback), comments = replies,
                )
            }
        }
    }

    private fun hide(id: String, state: FanboxPostState) {
        commentsJob?.cancel()
        replies = FanboxCommentsState.Locked
        _state.value = FanboxContent(id, state, comments = replies)
    }

    private fun loadPlans(creator: String) {
        _state.update { it.copy(plans = FanboxPlansState.Loading) }
        plansJob = request({ source.plans(creator) }) { result ->
            val plans = result.getOrNull()?.let { FanboxPlansState.Loaded(it) } ?: FanboxPlansState.Error()
            _state.update { it.copy(plans = plans) }
        }
    }

    private fun loadComments(id: String) {
        replies = FanboxCommentsState.Loading
        _state.update { it.copy(comments = replies) }
        commentsJob = request({ source.replies(id) }) { result ->
            replies = result.fold(
                onSuccess = { it?.let { items -> FanboxCommentsState.Loaded(items) } ?: FanboxCommentsState.Locked },
                onFailure = { FanboxCommentsState.Error() },
            )
            _state.update { if (it.post.postOrNull?.isRestricted == false) it.copy(comments = replies) else it }
        }
    }

    fun retry() {
        val id = state.value.id ?: return
        val filter = rules ?: return
        when (state.value.post) {
            FanboxPostState.LoginRequired -> select(id, filter, newSession = true)
            is FanboxPostState.Error -> loadPost(id, filter)
            else -> Unit
        }
    }

    fun retryPlans() {
        val current = state.value
        if (current.plans !is FanboxPlansState.Error) return
        current.post.postOrNull?.creatorId?.let(::loadPlans)
    }

    fun retryComments() {
        val current = state.value
        if (current.comments is FanboxCommentsState.Error && current.post.postOrNull?.isRestricted == false) {
            current.id?.let(::loadComments)
        }
    }
}
