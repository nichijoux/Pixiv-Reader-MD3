package com.pixiv.reader.core.comment.state

import com.pixiv.reader.core.interaction.CommentComposer
import com.pixiv.reader.core.interaction.CommentDrafts
import com.pixiv.reader.core.interaction.CommentSlice
import com.pixiv.reader.core.interaction.CommentThread
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.CoroutineStart
import android.util.Log
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Comment
import com.pixiv.api.model.Stamp
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.core.network.session.SessionRepository
import com.pixiv.reader.core.network.translate.TextTranslator
import com.pixiv.reader.core.comment.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

private const val TAG = "CommentList"

internal object AndroidCommentData : CommentData<Comment> {
    override val Comment.commentId get() = id
    override val Comment.postedAt get() = date
    override val Comment.bodyText get() = comment.orEmpty()
    override val Comment.authorId get() = user?.id
    override val Comment.authorName get() = user?.name
}

/** novel / illust 两套评论 API 路径与响应结构；[apiValue] 即接口 type 路径参数（全小写）。 */
enum class CommentTarget(val apiValue: String) {
    ILLUST("illust"),
    NOVEL("novel");

    companion object {
        /** null 或未知值回退 [NOVEL]。 */
        fun from(raw: String?): CommentTarget =
            if (raw == ILLUST.apiValue) ILLUST else NOVEL
    }
}

/**
 * novel / illust 共用（评论页与排行右栏）。`type`/`targetId` 取自 SavedStateHandle；内嵌 pane 无路由参数
 * （targetId=0）时不预载，由 [switchTo] 驱动。
 */
@HiltViewModel
class CommentListViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val pixivRepository: PixivRepository,
    private val sessionRepository: SessionRepository,
    private val userPreferences: UserPreferences,
    private val textTranslator: TextTranslator,
) : MessageViewModel() {

    private var target: CommentTarget = CommentTarget.from(savedStateHandle.get<String>("type"))
    private var targetId: Long = savedStateHandle.get<Long>("targetId") ?: 0L

    /** 当前登录用户 id（未登录为 0），用于判定「自己的评论」以暴露删除入口。 */
    val ownUid: Long get() = sessionRepository.session.loggedInUid

    private var targetGeneration = 0
    private val workKey get() = "${target.apiValue}:$targetId"
    private val drafts = CommentDrafts(pixivRepository::interactionVersion)
    internal val composer = CommentComposer(workKey, AndroidCommentData, drafts)
    internal val thread = CommentThread(viewModelScope, AndroidCommentData, pixivRepository::interactionVersion)

    private val _translations = MutableStateFlow<Map<Long, String>>(emptyMap())
    val translations: StateFlow<Map<Long, String>> = _translations.asStateFlow()

    private val _translatingIds = MutableStateFlow<Set<Long>>(emptySet())
    val translatingIds: StateFlow<Set<Long>> = _translatingIds.asStateFlow()

    /** 加载失败则面板只显示文本表情。 */
    private val _stamps = MutableStateFlow<List<Stamp>>(emptyList())
    val stamps: StateFlow<List<Stamp>> = _stamps.asStateFlow()
    private var stampsRequested = false

    init {
        viewModelScope.launch {
            combine(
                userPreferences.filterSpamComments,
                userPreferences.commentFilterRules,
                userPreferences.blockedUserIds,
                sessionRepository.activeUid,
            ) { spam, rules, blocked, uid -> thread.filter(uid, blocked, spam, rules) }.collect()
        }
        // 评论路由必有 type+targetId；排行右栏（无路由参数）不预载，等 switchTo
        if (targetId > 0L) {
            Log.d(TAG, "打开评论区 type=$target targetId=$targetId")
            loadComments()
            loadStamps()
        }
    }

    /**
     * 排行右栏选中项变化时调用：清空旧评论状态后重新加载；排序方向属用户偏好，不在切换时重置。
     */
    fun switchTo(newTarget: CommentTarget, newTargetId: Long) {
        if (newTargetId <= 0L || (newTarget == target && newTargetId == targetId)) return
        targetGeneration++
        target = newTarget
        targetId = newTargetId
        thread.clear()
        composer.switchTo(workKey)
        _translations.value = emptyMap()
        _translatingIds.value = emptySet()
        loadComments()
        loadStamps()
    }

    /** 切换单条评论的译文显示：已有译文则收起，否则发起翻译并按评论 ID 缓存。 */
    fun toggleTranslateComment(commentId: Long, rawText: String) {
        if (commentId <= 0L) return
        if (commentId in _translations.value) {
            _translations.value = _translations.value - commentId
            return
        }
        val text = rawText.trim()
        if (text.isEmpty() || commentId in _translatingIds.value) return
        val gen = targetGeneration
        _translatingIds.value = _translatingIds.value + commentId
        viewModelScope.launch {
            try {
                textTranslator.translate(text)
                    .onSuccess { translated ->
                        if (gen == targetGeneration) {
                            _translations.value = _translations.value + (commentId to translated)
                        }
                    }
                    .onFailure {
                        if (gen == targetGeneration) {
                            trySendMessage(UiMessage(R.string.comment_translate_failed, type = MessageType.ERROR))
                        }
                    }
            } finally {
                if (gen == targetGeneration) _translatingIds.value = _translatingIds.value - commentId
            }
        }
    }

    /**
     * 全屏评论页与 pane 各持一个 VM，贴纸目录每 VM 只请求一次。
     */
    private fun loadStamps() {
        // 贴纸目录与作品无关，切换作品时沿用成功结果；失败时允许下次重试。
        if (stampsRequested) return
        stampsRequested = true
        viewModelScope.launch {
            runCatching { pixivRepository.api.getStamps() }
                .onSuccess { _stamps.value = it.stamps }
                .onFailure {
                    stampsRequested = false
                    if (it is CancellationException) throw it
                }
        }
    }

    fun loadComments() {
        val type = target
        val id = targetId
        if (id <= 0L) return
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            thread.reload { cursor, parent ->
                val api = pixivRepository.api
                val result = when {
                    cursor != null -> api.getNextComments(cursor)
                    parent != null -> api.getCommentReplies(type.apiValue, parent)
                    type == CommentTarget.ILLUST -> api.getIllustComments(id)
                    else -> api.getNovelComments(id)
                }
                CommentSlice(result.comments.orEmpty(), result.next_url)
            }
        }
    }

    fun loadMoreComments() {
        viewModelScope.launch { thread.loadMore() }
    }

    fun postComment(stampId: Long? = null) {
        if (ownUid <= 0L || targetId <= 0L) return
        val generation = targetGeneration
        val type = target
        val id = targetId
        val address = composer.target.value
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val consumed = drafts.submit(address.work, address.parent, stampId) { text, parent, stamp ->
                    if (generation != targetGeneration) throw CancellationException("Comment target changed")
                    if (type == CommentTarget.ILLUST) pixivRepository.api.postIllustComment(id, text, parent, stamp)
                    else pixivRepository.api.postNovelComment(id, text, parent, stamp)
                } ?: return@launch
                if (generation != targetGeneration) return@launch
                composer.published(address, consumed)
                thread.published(address.root)
                trySendMessage(UiMessage(CoreR.string.core_comment_published, type = MessageType.SUCCESS))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (generation == targetGeneration) {
                    trySendMessage(UiMessage(CoreR.string.core_comment_failed, listOf(error.message.orEmpty()), MessageType.ERROR))
                }
            }
        }
    }

    fun deleteComment(commentId: Long) {
        val generation = targetGeneration
        val type = target.apiValue
        viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val removed = thread.delete(commentId, ownUid, readOnly = false) {
                    pixivRepository.api.deleteComment(type, commentId)
                }
                if (removed) sendMessage(UiMessage(CoreR.string.core_comment_deleted, type = MessageType.SUCCESS))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (generation == targetGeneration) {
                    sendMessage(UiMessage(CoreR.string.core_comment_delete_failed, listOf(error.message.orEmpty()), MessageType.ERROR))
                }
            }
        }
    }
}
