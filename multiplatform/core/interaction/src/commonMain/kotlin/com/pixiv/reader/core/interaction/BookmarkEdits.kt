package com.pixiv.reader.core.interaction

import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

// 批量操作常会移除本次会话从未编辑过的收藏。无变化时保留旧快照，淘汰与写入共用一次复制。
internal inline fun <V : Any> Map<String, V>.withBookmark(
    key: String, value: V?, limit: Int, evictable: (V) -> Boolean,
): Map<String, V> {
    val previous = this[key]
    if (previous == value) return this
    if (value == null) return this - key
    val updated = toMutableMap()
    if (previous == null && size >= limit) entries.firstOrNull { evictable(it.value) }?.let { updated.remove(it.key) }
    updated[key] = value
    return updated
}

/** 只缓存本次会话已确认写入的设置。不改变收藏布尔值的标签编辑也能通知其他页面。 */
class BookmarkWrites(version: () -> InteractionVersion) {
    private val writes = RelationWrites<String>(version)
    private val saved = MutableStateFlow<Map<String, BookmarkDraft>>(emptyMap())
    val confirmed = saved.asStateFlow()

    fun clear() {
        writes.clear()
        saved.value = emptyMap()
    }

    suspend fun submit(
        key: String,
        enabled: Boolean,
        draft: BookmarkDraft,
        current: () -> Boolean,
        publish: (Boolean, Boolean) -> Unit,
        send: suspend () -> Unit,
    ): Result<Unit> = writes.submit(
        key,
        if (enabled) RelationChange(true, draft.privateOnly, draft.tags) else RelationChange(false),
        current,
        publish,
        onConfirmed = {
            saved.update { it.withBookmark(key, draft.takeIf { enabled }, 512) { true } }
        },
        send = send,
    )
}

/** 宿主在界面线程编辑。每次打开有独立代次，即使先后两次打开同一作品也不接收旧的回显。 */
class BookmarkEdits(
    private val target: () -> String,
    private val version: () -> InteractionVersion,
) {
    private var key = ""
    private var owner = -1L
    private val mutable = MutableStateFlow(BookmarkEditState(BookmarkDraft(false), ready = false))
    val state = mutable.asStateFlow()
    val current get() = key == target() && owner == version().generation

    fun begin(bookmarked: Boolean, privateOnly: Boolean, confirmed: BookmarkDraft? = null) {
        key = target()
        owner = version().generation
        mutable.value = BookmarkEditState(
            if (bookmarked && confirmed != null) confirmed else BookmarkDraft(privateOnly),
            ready = !bookmarked || confirmed != null,
            opening = state.value.opening + 1,
        )
    }

    fun change(transform: (BookmarkDraft) -> BookmarkDraft) {
        val old = state.value
        if (!current || !old.ready) return
        val next = transform(old.draft)
        if (next != old.draft) mutable.value = old.copy(draft = next, revision = old.revision + 1)
    }

    suspend fun restore(fetch: suspend () -> BookmarkDraft) {
        val initial = state.value
        if (!current || initial.ready) return
        val source = version()
        val details = try {
            fetch()
        } catch (failure: Exception) {
            requireActive(initial, source)
            throw failure
        }
        requireActive(initial, source)
        if (mutable.value === initial) mutable.value = initial.copy(draft = details, ready = true)
    }

    /** 成功只消费发出时的版本。用户又改回相同内容时也保留新草稿。 */
    suspend fun save(send: suspend (BookmarkDraft) -> Unit): Boolean {
        val initial = state.value
        if (!current || !initial.ready || initial.saving) return false
        val source = version()
        mutable.value = initial.copy(saving = true)
        try {
            send(initial.draft)
        } finally {
            val actual = state.value
            if (actual.opening == initial.opening) mutable.value = actual.copy(saving = false)
            requireActive(initial, source)
        }
        return state.value.revision == initial.revision
    }

    private suspend fun requireActive(initial: BookmarkEditState, source: InteractionVersion) {
        currentCoroutineContext().ensureActive()
        if (state.value.opening != initial.opening || !current || source != version()) {
            throw CancellationException("Bookmark target changed")
        }
    }
}
