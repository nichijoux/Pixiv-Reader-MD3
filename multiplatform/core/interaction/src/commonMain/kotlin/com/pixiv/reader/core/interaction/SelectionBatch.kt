package com.pixiv.reader.core.interaction

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

fun <K> Set<K>.toggleSelection(key: K): Set<K> = if (key in this) this - key else this + key

data class BatchResult<K>(val succeeded: Set<K>, val skipped: Set<K>, val failed: Set<K>)

/** 在点击时冻结选择与会话。每项开始前重新判断是否已收藏，重复添加会改写私密性和标签。 */
class SelectionBatch<K : Any>(
    selection: Collection<K>,
    private val operation: BatchOperation,
    private val version: () -> InteractionVersion,
) {
    private val source = version()
    private val keys = if (selection is Set<*>) selection.toList() else selection.distinct()

    suspend fun run(
        bookmarked: suspend (K) -> Boolean,
        onProgress: (key: K, retry: Boolean, done: Int, total: Int) -> Unit = { _, _, _, _ -> },
        apply: suspend (K, Boolean?) -> Unit,
    ): BatchResult<K> {
        val succeeded = linkedSetOf<K>()
        val skipped = linkedSetOf<K>()
        val failed = linkedSetOf<K>()
        keys.forEachIndexed { index, key ->
            requireCurrent()
            try {
                if (operation == BatchOperation.ADD && bookmarked(key)) {
                    skipped += key
                } else {
                    requireCurrent()
                    apply(key, operation.bookmark)
                    succeeded += key
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                failed += key
            }
            requireCurrent()
            onProgress(key, key in failed, index + 1, keys.size)
        }
        return BatchResult(succeeded, skipped, failed)
    }

    private suspend fun requireCurrent() {
        currentCoroutineContext().ensureActive()
        if (version() != source) throw CancellationException("Batch session changed")
    }
}

/** 一次批量操作限定在同一作品类型。取消时保留失败和尚未开始的项，切号则不回填。 */
class WorkBatch(
    private val scope: CoroutineScope,
    private val version: () -> InteractionVersion,
) {
    private var job: Job? = null
    private val fraction = MutableStateFlow<Float?>(null)
    val progress = fraction.asStateFlow()

    fun cancel() { job?.cancel() }

    fun start(
        ids: Set<Long>,
        action: BatchOperation,
        draft: BookmarkDraft,
        known: (Long) -> Boolean?,
        lookup: (suspend (Long) -> Boolean)? = null,
        apply: suspend (Long, Boolean?, BookmarkDraft) -> Unit,
        onRemaining: (Set<Long>) -> Unit,
        onResult: suspend (BatchResult<Long>) -> Unit,
    ) {
        if (ids.isEmpty() || !fraction.compareAndSet(null, 0f)) return
        val source = version()
        val batch = SelectionBatch(ids, action, version)
        val remaining = ids.toMutableSet()
        val edit = if (action.bookmark == true) draft else BookmarkDraft(false)
        val request = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = batch.run(
                    bookmarked = { id ->
                        val present = known(id) ?: run {
                            val remote = requireNotNull(lookup).invoke(id)
                            known(id) ?: remote
                        }
                        if (present) remaining.remove(id)
                        present
                    },
                    onProgress = { _, _, done, total -> fraction.value = done.toFloat() / total },
                ) { id, enabled ->
                    apply(id, enabled, edit)
                    // 成功返回后到下一次进度通知前仍可能被取消，不能让用户重试已完成的写入。
                    remaining.remove(id)
                }
                onResult(result)
            } finally {
                if (source == version()) onRemaining(remaining)
            }
        }
        job = request
        // 首次调度前取消时不会进入协程体，进度也必须解锁。
        request.invokeOnCompletion {
            job = null
            fraction.value = null
        }
        request.start()
    }
}
