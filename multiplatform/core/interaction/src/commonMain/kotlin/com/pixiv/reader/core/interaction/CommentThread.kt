package com.pixiv.reader.core.interaction

import kotlinx.coroutines.CoroutineStart
import com.pixiv.reader.core.comment.state.CommentData
import com.pixiv.reader.core.comment.state.CommentReplies
import com.pixiv.reader.core.comment.state.CommentSortOrder
import com.pixiv.reader.core.comment.state.sortCommentsForDisplay
import com.pixiv.reader.core.common.filter.CommentSpamFilter
import com.pixiv.reader.core.common.model.PageWindow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class CommentSlice<C>(val items: List<C>, val cursor: String? = null)

data class CommentPageState<C>(
    val items: List<C> = emptyList(),
    val cursor: String? = null,
    val loading: Boolean = false,
    val loadingMore: Boolean = false,
    val error: String? = null,
)

data class VisibleComments<C>(
    val items: List<C> = emptyList(),
    val replies: Map<Long, List<C>> = emptyMap(),
    val rawCount: Int = 0,
    val hidden: Int = 0,
)

/** 宿主只负责将游标和父评论映射到对应站点。回复的重试、展开与加载互不影响。 */
class CommentThread<C : Any>(
    private val scope: CoroutineScope,
    private val fields: CommentData<C>,
    private val version: () -> InteractionVersion,
) {
    private val ownerGeneration = version().generation
    private val mutable = MutableStateFlow(CommentPageState<C>())
    val page = mutable.asStateFlow()
    private var fetch: (suspend (cursor: String?, parent: Long?) -> CommentSlice<C>)? = null
    private var generation = 0L
    private var selection = 0L
    private var refreshing = false
    private val known = mutableSetOf<Long>()
    private val visited = mutableSetOf<String>()
    private val deleted = mutableSetOf<Long>()
    private val replies = CommentReplies<C>(scope)
    val repliesLoading = replies.loading
    val repliesFailed = replies.failed
    private val expanded = MutableStateFlow<Set<Long>>(emptySet())
    val expandedReplies = expanded.asStateFlow()
    private val sort = MutableStateFlow(CommentSortOrder.NEWEST_FIRST)
    val order = sort.asStateFlow()
    private val showAll = MutableStateFlow(false)
    val showFiltered = showAll.asStateFlow()

    private var ownUid = 0L
    private var blockedUsers = emptySet<Long>()
    private var isSpam: (String?) -> Boolean = { false }
    private val visible = MutableStateFlow(VisibleComments<C>())
    val content = visible.asStateFlow()

    init {
        scope.launch { replies.items.collect { render() } }
    }

    private fun render() = with(fields) {
        val state = page.value
        val nested = replies.items.value
        var hidden = 0
        var count = 0
        fun accepted(row: C, root: Boolean): Boolean {
            if (row.commentId in deleted) return false
            val author = row.authorId
            val own = ownUid > 0 && ownUid == author
            if (!own && author in blockedUsers) return false
            if (root) count++
            if (!own && isSpam(row.bodyText)) {
                hidden++
                return showAll.value
            }
            return true
        }
        val rows = state.items.filter { accepted(it, true) }
        val children = buildMap {
            for (item in rows) {
                val id = item.commentId
                val list = nested[id] ?: continue
                put(id, list.filter { accepted(it, false) })
            }
        }
        visible.value = VisibleComments(
            sortCommentsForDisplay(rows, sort.value) { it.postedAt }, children,
            if (state.cursor == null) count else state.items.size, hidden,
        )
    }

    fun filter(uid: Long, blocked: Collection<Long>, spam: Boolean, custom: List<String>) {
        ownUid = uid
        blockedUsers = blocked.toSet()
        isSpam = CommentSpamFilter.compile(spam, custom)
        render()
    }

    fun toggleSort() {
        sort.value = if (sort.value == CommentSortOrder.NEWEST_FIRST) CommentSortOrder.OLDEST_FIRST
        else CommentSortOrder.NEWEST_FIRST
        render()
    }

    fun toggleShowFiltered() {
        showAll.value = !showAll.value
        render()
    }

    fun toggleReplies(parent: Long) {
        expanded.value = expanded.value.toggleSelection(parent)
    }

    fun clear() {
        selection++
        generation++
        refreshing = false
        fetch = null
        known.clear()
        visited.clear()
        replies.clear()
        expanded.value = emptySet()
        showAll.value = false
        deleted.clear()
        visible.value = VisibleComments()
        mutable.value = CommentPageState()
    }

    suspend fun reload(load: suspend (String?, Long?) -> CommentSlice<C>) {
        fetch = load
        replies.clear()
        expanded.value = emptySet()
        request(more = false, preserve = false)
    }

    suspend fun loadMore() = request(more = true, preserve = true)

    private suspend fun request(more: Boolean, preserve: Boolean) {
        val load = fetch ?: return
        val owner = version()
        if (owner.generation != ownerGeneration) return
        val old = mutable.value
        if (more && (refreshing || old.loadingMore || old.cursor == null)) return
        val ticket = ++generation
        refreshing = !more
        val keep = preserve && old.items.isNotEmpty()
        mutable.value = when {
            more -> old.copy(loadingMore = true, error = null)
            keep -> old.copy(loadingMore = false, error = null)
            else -> CommentPageState(loading = true)
        }
        if (!keep) visible.value = VisibleComments()
        val window = PageWindow(
            start = if (more) old.cursor else null,
            known = if (more) known else emptySet(),
            visited = if (more) visited else emptySet(),
            keyOf = { row: C -> with(fields) { row.commentId.takeIf { it > 0 } } },
            accepts = { true },
        )
        try {
            do {
                val next = load(window.cursor, null)
                currentCoroutineContext().ensureActive()
                if (ticket != generation || owner != version()) return
            } while (window.append(next.items, next.cursor))
            if (!more) {
                known.clear()
                visited.clear()
            }
            known.addAll(window.keys)
            visited.addAll(window.consumed)
            val rows = if (more) old.items + window.items else window.items
            mutable.value = CommentPageState(rows, window.cursor)
            render()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (failure: Exception) {
            if (generation == ticket && owner == version() && (!keep || more)) {
                mutable.value = mutable.value.copy(error = failure.message.orEmpty())
            }
        } finally {
            if (generation == ticket) {
                refreshing = false
                mutable.value = mutable.value.copy(loading = false, loadingMore = false)
            }
        }
    }

    fun loadReplies(parent: Long) {
        val load = fetch ?: return
        val owner = version()
        if (parent <= 0 || owner.generation != ownerGeneration || parent in deleted) return
        replies.load(parent) {
            if (owner != version()) throw CancellationException("Reply session changed")
            try {
                load(null, parent).items.distinctBy { with(fields) { it.commentId } }
            } finally {
                if (owner != version()) throw CancellationException("Reply session changed")
            }
        }
    }

    fun retryReplies(parent: Long) {
        replies.invalidate(parent)
        loadReplies(parent)
    }

    fun published(parent: Long?) {
        if (parent != null) {
            expanded.value += parent
            retryReplies(parent)
        }
        scope.launch(start = CoroutineStart.UNDISPATCHED) { request(more = false, preserve = true) }
    }

    /** 只信任线程中实际存在的作者。删除失败时去掉临时遮挡，保留其间加载的其它页。 */
    suspend fun delete(id: Long, uid: Long, readOnly: Boolean, send: suspend () -> Unit): Boolean {
        val owner = version()
        if (readOnly || uid <= 0 || id <= 0 || id in deleted || owner.generation != ownerGeneration) return false
        fun owns(row: C) = with(fields) { row.commentId == id && row.authorId == uid }
        val parent = replies.items.value.entries.firstOrNull { it.value.any(::owns) }?.key
        if (parent == null && page.value.items.none(::owns)) return false
        if (parent != null && (parent in deleted || page.value.items.none { with(fields) { it.commentId == parent } })) return false
        val work = selection
        deleted += id
        render()
        var confirmed = false
        try {
            send()
            currentCoroutineContext().ensureActive()
            confirmed = work == selection && owner == version()
        } finally {
            if (work == selection && !confirmed) {
                deleted -= id
                render()
            }
            if (work != selection || owner != version()) throw CancellationException("Comment target changed")
        }
        if (parent == null) {
            replies.invalidate(id)
            expanded.value -= id
        } else {
            retryReplies(parent)
            scope.launch(start = CoroutineStart.UNDISPATCHED) { request(more = false, preserve = true) }
        }
        return true
    }
}
