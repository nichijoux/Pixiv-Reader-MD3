package com.pixiv.reader.core.interaction

import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.CommentSource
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

/** 草稿和写操作跟随账号。独立窗口可在评论页关闭后继续发送，内嵌面板则在切换作品时终止。 */
class CommentActions<C : Any, S : Any>(
    private val scope: CoroutineScope,
    internal val source: CommentSource<C, S>,
    internal val version: () -> InteractionVersion,
    private val canWrite: () -> Boolean,
    private val retainOnClose: Boolean = false,
    internal val failed: (Exception, deleting: Boolean) -> Unit,
    internal val completed: (deleting: Boolean) -> Unit,
) {
    val drafts = CommentDrafts(version)

    fun post(
        work: Work,
        parent: Long?,
        stamp: Long?,
        current: () -> Boolean = { true },
        published: (Boolean) -> Unit,
    ) {
        if (!canWrite() || work.id <= 0L || !work.isImage && !work.isNovel) return
        fun active() = canWrite() && (retainOnClose || current())
        drafts.post(scope, work.key, parent, stamp, send = { text, reply, sticker ->
            if (!active()) throw CancellationException("Comment target changed")
            source.post(work, text, reply, sticker)
            if (!active()) throw CancellationException("Comment target changed")
        }, failed = { if (active()) failed(it, false) }) { consumed ->
            published(consumed)
            completed(false)
        }
    }
}

/** 同一评论面板保留排序和分作品草稿。换作品或连接时废弃旧页、回复和译文。 */
class CommentSession<C : Any, S : Any>(
    private val scope: CoroutineScope,
    fields: CommentData<C>,
    private val actions: CommentActions<C, S>,
    private val translator: TranslationClient,
    private val translationFailed: () -> Unit,
) {
    private val version = actions.version
    val thread = CommentThread(scope, fields, version)
    val composer = CommentComposer("", fields, actions.drafts)
    private var selection = 0L
    private var owner = version()
    private var target: Work? = null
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

    fun select(work: Work, readOnly: Boolean = false) {
        val sameConnection = owner == version()
        if (sameConnection && target?.key == work.key && writable == !readOnly) return
        writable = !readOnly
        target = work
        selection++
        owner = version()
        thread.clear()
        if (composer.target.value.work != work.key) composer.switchTo(work.key)
        clearTranslations()
        reload()
        if (!sameConnection || !writable) {
            directory?.cancel()
            stickers.value = emptyList()
        }
        if (writable && stickers.value.isEmpty() && directory?.isActive != true) {
            val source = owner
            directory = scope.launch {
                val items = optional { actions.source.stickers() } ?: return@launch
                ensureActive()
                if (source == version()) stickers.value = items
            }
        }
    }

    fun reload() {
        val work = target ?: return
        request?.cancel()
        request = scope.launch(start = CoroutineStart.UNDISPATCHED) {
            thread.reload { cursor, parent -> actions.source.comments(work, cursor, parent) }
        }
    }

    fun loadMore() {
        scope.launch { thread.loadMore() }
    }

    private fun currentCheck(): () -> Boolean {
        val selected = selection
        val connection = version()
        return { selected == selection && scope.isActive && version() == connection }
    }

    fun post(stamp: Long?) {
        val work = target ?: return
        if (!writable) return
        val current = currentCheck()
        val address = composer.target.value
        actions.post(work, address.parent, stamp, current) { consumed ->
            if (current()) {
                composer.published(address, consumed)
                thread.published(address.root)
            }
        }
    }

    fun delete(id: Long, uid: Long) {
        val work = target ?: return
        val current = currentCheck()
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try {
                val removed = thread.delete(id, uid, !writable) { actions.source.deleteComment(id, work.isNovel) }
                if (removed && current()) actions.completed(true)
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                if (current()) actions.failed(error, true)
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
