package com.pixiv.reader.core.data

import com.pixiv.reader.core.common.model.SeriesDetailInfo
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal class SeriesDetailLoader(private val cache: SeriesDetailCache) {

    suspend fun backfillInfos(
        target: MutableStateFlow<Map<Long, SeriesDetailInfo>>,
        ids: List<Long>,
        concurrency: Int = 4,
        forceRefresh: Boolean = false,
        onError: (id: Long, error: Throwable) -> Unit = { _, _ -> },
        fetch: suspend (id: Long) -> SeriesDetailInfo?,
    ) = backfillInto(target, ids, concurrency, forceRefresh, select = { it }, onError = onError, fetch = fetch)

    /** 过期数据也先回填，后台刷新失败时保留原值，下次访问再试。 */
    suspend fun <T> backfillInto(
        target: MutableStateFlow<Map<Long, T>>,
        ids: List<Long>,
        concurrency: Int = 4,
        forceRefresh: Boolean = false,
        select: (SeriesDetailInfo) -> T?,
        onError: (id: Long, error: Throwable) -> Unit = { _, _ -> },
        fetch: suspend (id: Long) -> SeriesDetailInfo?,
    ) {
        val displayed = target.value
        val cached = mutableMapOf<Long, T>()
        val toFetch = linkedSetOf<Long>()
        for (id in ids) {
            val entry = cache.entry(id)
            val value = entry?.info?.let(select)
            if (value != null && value != displayed[id]) cached[id] = value
            // 续页传入整份列表。仅因容量淘汰的已展示项不必每页重拉，显式刷新时仍会更新。
            val needsUpdate = if (entry == null) id !in displayed else !entry.isFresh
            if (forceRefresh || needsUpdate) toFetch += id
        }
        if (cached.isNotEmpty()) target.update { it + cached }
        if (toFetch.isEmpty()) return
        val sem = Semaphore(concurrency)
        coroutineScope {
            toFetch.forEach { id ->
                launch {
                    sem.withPermit {
                        val info = try {
                            cache.getOrFetch(id, forceRefresh) { fetch(id) }
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            onError(id, e)
                            null
                        }
                        val value = info?.let(select) ?: return@withPermit
                        target.update { it + (id to value) }
                    }
                }
            }
        }
    }
}
