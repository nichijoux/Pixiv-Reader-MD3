package com.pixiv.reader.core.interaction

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import com.pixiv.reader.core.comment.state.CommentData
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine

fun commentDraftKey(work: String, parent: Long?) = "comment:$work:${parent ?: 0L}"

/** 草稿仓随宿主会话销毁。贴纸只发空正文，不消费输入框；重新键入相同文本也算新版本。 */
class CommentDrafts(private val version: () -> InteractionVersion) {
    private val ownerGeneration = version().generation
    private val mutable = MutableStateFlow<Map<String, String>>(emptyMap())
    val texts = mutable.asStateFlow()
    private val pending = mutableSetOf<String>()
    private val revisions = mutableMapOf<String, Any>()

    fun read(key: String) = texts.value[key].orEmpty()

    fun busy(key: String) = key in pending

    fun edit(key: String, value: String) {
        if (value == read(key)) return
        if (value.isEmpty()) {
            revisions.remove(key)
            mutable.value -= key
        } else {
            revisions[key] = Any()
            mutable.value += key to value
        }
    }

    fun post(
        scope: CoroutineScope,
        work: String,
        parent: Long?,
        stamp: Long?,
        send: suspend (String, Long?, Long?) -> Unit,
        failed: (Exception) -> Unit,
        published: (Boolean) -> Unit,
    ) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                submit(work, parent, stamp, send)?.let(published)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                failed(error)
            }
        }
    }

    /** 返回 null 表示没有请求，true 表示本次提交消费了原草稿。 */
    suspend fun submit(
        work: String,
        parent: Long?,
        stamp: Long?,
        send: suspend (String, Long?, Long?) -> Unit,
    ): Boolean? {
        val owner = version()
        if (owner.generation != ownerGeneration || stamp != null && stamp <= 0) return null
        val key = commentDraftKey(work, parent)
        val text = if (stamp == null) read(key).trim() else ""
        if (text.isBlank() && stamp == null || !pending.add(key)) return null
        val submitted = revisions[key]
        try {
            // 先锁定点击时的草稿，再把写入交还宿主调度，避免同一轮输入事件重复入队。
            yield()
            if (owner != version()) throw CancellationException("Comment session changed")
            send(text, parent?.takeIf { it > 0 }, stamp)
        } finally {
            pending.remove(key)
            currentCoroutineContext().ensureActive()
            if (owner != version()) throw CancellationException("Comment session changed")
        }
        if (stamp != null || revisions[key] !== submitted) return false
        edit(key, "")
        return true
    }
}

class CommentDestination<C : Any>(
    val work: String,
    val parent: Long? = null,
    val root: Long? = parent,
    val reply: C? = null,
) {
    val key = commentDraftKey(work, parent)
}

/** 只处理编辑器输出的原始文本。提及胶囊、表情和光标位置仍交给各自输入法。 */
class CommentComposer<C : Any>(
    work: String,
    private val fields: CommentData<C>,
    private val drafts: CommentDrafts,
) {
    private val selection = MutableStateFlow(CommentDestination<C>(work))
    val target = selection.asStateFlow()
    val currentText get() = drafts.read(selection.value.key)
    val draft = combine(selection, drafts.texts) { address, values -> values[address.key].orEmpty() }

    fun switchTo(work: String) {
        selection.value = CommentDestination(work)
    }

    fun replyTo(comment: C, root: Long) = with(fields) {
        val id = comment.commentId
        if (id <= 0L) return@with
        val next = CommentDestination(selection.value.work, id, root.takeIf { it > 0 } ?: id, comment)
        val name = comment.authorName
        if (!name.isNullOrBlank() && drafts.read(next.key).isEmpty()) drafts.edit(next.key, "@$name ")
        selection.value = next
    }

    fun edit(value: String) = with(fields) {
        val current = selection.value
        val name = current.reply?.authorName
        if (!name.isNullOrBlank() && !value.startsWith("@$name ")) {
            drafts.edit(current.key, "")
            switchTo(current.work)
            if (value.isNotBlank()) drafts.edit(selection.value.key, value)
        } else {
            drafts.edit(current.key, value)
        }
    }

    fun published(address: CommentDestination<C>, consumed: Boolean) {
        if (consumed && address === selection.value) switchTo(address.work)
    }
}
