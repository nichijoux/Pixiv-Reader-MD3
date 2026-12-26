package com.pixiv.reader.core.interaction

import com.pixiv.reader.core.comment.state.CommentData
import com.pixiv.reader.core.common.model.optional
import com.pixiv.reader.core.network.translate.TranslationClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** 同一评论面板保留排序和分作品草稿。换作品或连接时废弃旧页、回复和译文。 */
class CommentSession<C : Any, S : Any>(
    private val scope: CoroutineScope,
    fields: CommentData<C>,
    drafts: CommentDrafts,
    private val version: () -> InteractionVersion,
    private val translator: TranslationClient,
    private val translationFailed: () -> Unit,
) {
    val thread = CommentThread(scope, fields, version)
    val composer = CommentComposer("", fields, drafts)
    private var selection = 0L
    private var owner = version()
    private var load: (suspend (String?, Long?) -> CommentSlice<C>)? = null
    private var request: Job? = null
    private var writable = false
    private var directory: Job? = null
    private val stickers = MutableStateFlow<List<S>>(emptyList())
    val stamps = stickers.asStateFlow()
    private val results = MutableStateFlow<Map<Long, String>>(emptyMap())
    val translations = results.asStateFlow()
    private val pending = MutableStateFlow<Set<Long>>(emptySet())
    val translating = pending.asStateFlow()
    private val jobs = mutableMapOf<Long, Job>()

    init {
        scope.launch {
            var config = translator.settings.value
            translator.settings.collect {
                if (it != config) {
                    config = it
                    clearTranslations()
                }
            }
        }
    }

    fun select(
        work: String,
        loadStamps: (suspend () -> List<S>)?,
        fetch: suspend (String?, Long?) -> CommentSlice<C>,
    ) {
        val sameConnection = owner == version()
        if (sameConnection && load != null && composer.target.value.work == work && writable == (loadStamps != null)) return
        writable = loadStamps != null
        selection++
        owner = version()
        thread.clear()
        if (composer.target.value.work != work) composer.switchTo(work)
        clearTranslations()
        load = fetch
        reload()
        if (!sameConnection || loadStamps == null) {
            directory?.cancel()
            stickers.value = emptyList()
        }
        if (loadStamps != null && stickers.value.isEmpty() && directory?.isActive != true) {
            val source = owner
            directory = scope.launch {
                val items = optional { loadStamps() } ?: return@launch
                ensureActive()
                if (source == version()) stickers.value = items
            }
        }
    }

    fun reload() {
        val fetch = load ?: return
        request?.cancel()
        request = scope.launch(start = CoroutineStart.UNDISPATCHED) { thread.reload(fetch) }
    }

    fun loadMore() {
        scope.launch { thread.loadMore() }
    }

    fun currentCheck(): () -> Boolean {
        val selected = selection
        val connection = version()
        return { selected == selection && scope.isActive && version() == connection }
    }

    fun post(stamp: Long?, submit: (Long?, Long?, (Boolean) -> Unit) -> Unit) {
        if (!writable) return
        val current = currentCheck()
        val address = composer.target.value
        submit(address.parent, stamp) { consumed ->
            if (current()) {
                composer.published(address, consumed)
                thread.published(address.root)
            }
        }
    }

    fun delete(
        id: Long,
        uid: Long,
        readOnly: Boolean,
        send: suspend () -> Unit,
        failed: (Exception) -> Unit,
        removed: () -> Unit,
    ) {
        val current = currentCheck()
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                if (thread.delete(id, uid, readOnly || !writable, send)) removed()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (current()) failed(error)
            }
        }
    }

    private fun clearTranslations() {
        val running = jobs.values.toList()
        jobs.clear()
        running.forEach { it.cancel() }
        results.value = emptyMap()
        pending.value = emptySet()
    }

    fun translate(id: Long, raw: String) {
        if (id <= 0L || id in pending.value) return
        if (id in results.value) {
            results.value -= id
            return
        }
        val text = raw.trim()
        if (text.isBlank()) return
        val selected = selection
        val connection = version()
        val config = translator.settings.value
        fun current() = selected == selection && connection == version() && config == translator.settings.value
        pending.value += id
        // 先登记再启动，缓存命中时也能在同一次调用中安全移除。
        val job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val translated = translator.translate(text, translator.language(config))
                ensureActive()
                if (current()) results.value += id to translated
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (isActive && current()) translationFailed()
            } finally {
                if (jobs[id] === coroutineContext[Job]) {
                    jobs.remove(id)
                    pending.value -= id
                }
            }
        }
        jobs[id] = job
        job.start()
    }
}
