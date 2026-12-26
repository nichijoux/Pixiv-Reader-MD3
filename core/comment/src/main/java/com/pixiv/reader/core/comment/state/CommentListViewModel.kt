package com.pixiv.reader.core.comment.state

import com.pixiv.reader.core.interaction.CommentSession
import com.pixiv.reader.core.network.feed.workComments
import com.pixiv.reader.core.network.feed.publishComment
import com.pixiv.reader.core.interaction.CommentDrafts
import com.pixiv.reader.core.interaction.CommentSlice
import kotlinx.coroutines.flow.collect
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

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
    textTranslator: TextTranslator,
) : MessageViewModel() {

    val ownUid: Long get() = sessionRepository.session.loggedInUid
    private var target = CommentTarget.from(savedStateHandle.get<String>("type"))
    private var targetId = savedStateHandle.get<Long>("targetId") ?: 0L
    private val drafts = CommentDrafts(pixivRepository::interactionVersion)
    internal val comments = CommentSession<Comment, Stamp>(
        viewModelScope, AndroidCommentData, drafts, pixivRepository::interactionVersion, textTranslator.client,
    ) {
        trySendMessage(UiMessage(R.string.comment_translate_failed, type = MessageType.ERROR))
    }

    init {
        viewModelScope.launch {
            combine(
                userPreferences.filterSpamComments,
                userPreferences.commentFilterRules,
                userPreferences.blockedUserIds,
                sessionRepository.activeUid,
            ) { spam, rules, blocked, uid -> comments.thread.filter(uid, blocked, spam, rules) }.collect()
        }
        if (targetId > 0) switchTo(target, targetId)
    }

    fun switchTo(newTarget: CommentTarget, newTargetId: Long) {
        if (newTargetId <= 0) return
        target = newTarget
        targetId = newTargetId
        comments.select("${newTarget.apiValue}:$newTargetId", { pixivRepository.request { getStamps().stamps.orEmpty() } }) { cursor, parent ->
            val result = pixivRepository.request {
                workComments(newTarget == CommentTarget.NOVEL, newTargetId, cursor, parent)
            }
            CommentSlice(result.comments.orEmpty(), result.next_url)
        }
    }

    fun postComment(parent: Long?, stamp: Long?, published: (Boolean) -> Unit) {
        if (ownUid <= 0L || targetId <= 0L) return
        val current = comments.currentCheck()
        val type = target
        val id = targetId
        drafts.post(viewModelScope, comments.composer.target.value.work, parent, stamp, send = { text, reply, sticker ->
            if (!current()) throw CancellationException("Comment target changed")
            pixivRepository.request { publishComment(type == CommentTarget.NOVEL, id, text, reply, sticker) }
            if (!current()) throw CancellationException("Comment target changed")
        }, failed = { error ->
            if (current()) trySendMessage(UiMessage(CoreR.string.core_comment_failed, listOf(error.message.orEmpty()), MessageType.ERROR))
        }) { consumed ->
            published(consumed)
            trySendMessage(UiMessage(CoreR.string.core_comment_published, type = MessageType.SUCCESS))
        }
    }

    fun deleteComment(commentId: Long) {
        val type = target.apiValue
        comments.delete(commentId, ownUid, readOnly = false, send = {
            pixivRepository.request { deleteComment(type, commentId) }
        }, failed = { error ->
            trySendMessage(UiMessage(CoreR.string.core_comment_delete_failed, listOf(error.message.orEmpty()), MessageType.ERROR))
        }) {
            trySendMessage(UiMessage(CoreR.string.core_comment_deleted, type = MessageType.SUCCESS))
        }
    }
}
