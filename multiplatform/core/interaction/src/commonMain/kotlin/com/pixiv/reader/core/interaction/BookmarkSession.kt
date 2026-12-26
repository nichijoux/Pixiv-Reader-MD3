package com.pixiv.reader.core.interaction

import com.pixiv.reader.core.common.model.optional
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** 详情和快捷编辑共用一份回显规则。目录跟随公开范围，已确认的值不能覆盖正在编辑的草稿。 */
class BookmarkSession(
    private val scope: CoroutineScope,
    private val version: () -> InteractionVersion,
    private val writes: BookmarkWrites,
    private val key: () -> String,
    private val defaultPrivate: () -> Boolean,
    private val details: suspend () -> BookmarkDraft,
    private val tags: suspend (Boolean) -> List<String>,
    private val submit: suspend (BookmarkDraft, Boolean) -> Unit,
    private val onLoadError: ((Throwable) -> Unit)? = null,
) : BookmarkForm {
    private val edits = BookmarkEdits(key, version)
    override val state = edits.state
    private var wasBookmarked = false
    private val visible = MutableStateFlow(false)
    override val isOpen = visible.asStateFlow()
    private val privacy = MutableStateFlow(false)
    val committedPrivate = privacy.asStateFlow()
    private val directory = MutableStateFlow(emptyList<String>())
    override val allTags = directory.asStateFlow()
    private val loading = MutableStateFlow(false)
    override val tagsLoading = loading.asStateFlow()
    private val failed = MutableStateFlow(false)
    override val loadFailed = failed.asStateFlow()
    private var lookup: Job? = null
    private var catalog: Job? = null
    private var generation = 0L

    fun observeConfirmedEdits() {
        scope.launch {
            writes.confirmed.map { it[key()] }.distinctUntilChanged().collect { confirmed ->
                if (confirmed == null || !edits.current) return@collect
                privacy.value = confirmed.privateOnly
                if (!state.value.saving && (!visible.value || state.value.revision == 0L)) bind(true)
            }
        }
    }

    fun bind(bookmarked: Boolean) {
        if (edits.current && (state.value.saving || visible.value && state.value.revision > 0)) return
        lookup?.cancel()
        cancelDirectory()
        wasBookmarked = bookmarked
        val confirmed = if (bookmarked) writes.confirmed.value[key()] else null
        val fallback = defaultPrivate()
        edits.begin(bookmarked, fallback, confirmed)
        failed.value = false
        privacy.value = confirmed?.privateOnly ?: fallback
        if (!state.value.ready) retry() else if (visible.value) loadTags()
    }

    fun open() {
        if (!edits.current) return
        visible.value = true
        if (failed.value) retry()
        else if (state.value.ready && directory.value.isEmpty()) loadTags()
    }

    override fun close() {
        visible.value = false
    }

    fun dispose() {
        close()
        lookup?.cancel()
        cancelDirectory()
    }

    override fun setRestrict(privateOnly: Boolean) {
        if (!edits.current || !state.value.ready || privateOnly == state.value.draft.privateOnly) return
        edits.change { it.copy(privateOnly = privateOnly) }
        cancelDirectory()
        loadTags()
    }

    override fun toggleTag(name: String) = edits.change { it.toggle(name) }

    override fun createTag(name: String) = edits.change { it.create(name) }

    override fun retry() {
        if (!edits.current || state.value.ready) return
        lookup?.cancel()
        val opening = state.value.opening
        failed.value = false
        lookup = scope.launch {
            try {
                edits.restore(details)
                privacy.value = state.value.draft.privateOnly
                if (visible.value) loadTags()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onLoadError?.invoke(e)
            } finally {
                if (opening == state.value.opening) failed.value = !state.value.ready
            }
        }
    }

    suspend fun save(): Result<Unit> {
        val draft = state.value.draft
        return try {
            val consumed = edits.save { submit(it, wasBookmarked) }
            if (!consumed) throw CancellationException("Bookmark draft changed")
            privacy.value = draft.privateOnly
            wasBookmarked = true
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun cancelDirectory() {
        generation++
        catalog?.cancel()
        loading.value = false
        directory.value = emptyList()
    }

    private fun loadTags() {
        catalog?.cancel()
        val request = ++generation
        val source = version()
        val privateOnly = state.value.draft.privateOnly
        catalog = scope.launch {
            loading.value = true
            try {
                val result = optional { tags(privateOnly) } ?: return@launch
                ensureActive()
                if (request == generation && edits.current && source == version()) directory.value = result
            } finally {
                if (request == generation) loading.value = false
            }
        }
    }
}
