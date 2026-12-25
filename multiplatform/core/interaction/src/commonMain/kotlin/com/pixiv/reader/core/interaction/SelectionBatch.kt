package com.pixiv.reader.core.interaction

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

enum class BatchOperation(val bookmark: Boolean?) {
    ADD(true), EDIT(true), REMOVE(false), DOWNLOAD(null),
}

fun <K> Set<K>.toggleSelection(key: K): Set<K> = if (key in this) this - key else this + key

data class BatchResult<K>(val succeeded: Set<K>, val skipped: Set<K>, val failed: Set<K>)

/** 在点击时冻结选择与会话。每项开始前重新判断是否已收藏，重复添加会改写私密性和标签。 */
class SelectionBatch<K : Any>(
    selection: Collection<K>,
    private val operation: BatchOperation,
    private val version: () -> InteractionVersion,
) {
    private val source = version()
    private val keys = selection.distinct()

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
