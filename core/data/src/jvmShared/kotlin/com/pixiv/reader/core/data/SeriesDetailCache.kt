package com.pixiv.reader.core.data

import kotlinx.coroutines.flow.MutableStateFlow
import com.pixiv.api.model.IllustSeriesResp
import com.pixiv.api.model.NovelSeriesResp
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.common.model.cardCoverUrl
import com.pixiv.reader.core.common.model.squareCover
import java.util.LinkedHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.job

internal class SeriesCaches(val generation: Long = 0L) {
    // 漫画和小说的系列 ID 分属不同命名空间，缓存和在途请求都不能混用。
    val novelCache = SeriesDetailCache()
    val novels = SeriesDetailLoader(novelCache)
    val mangaCache = SeriesDetailCache()
    val manga = SeriesDetailLoader(mangaCache)

    suspend fun fill(
        ids: List<Long>,
        target: MutableStateFlow<Map<Long, SeriesDetailInfo>>,
        novel: Boolean,
        concurrency: Int = 4,
        forceRefresh: Boolean = false,
        fetch: suspend (Long) -> SeriesDetailInfo,
    ) {
        val loader = if (novel) novels else manga
        loader.backfillInfos(target, ids, concurrency, forceRefresh, fetch = fetch)
    }
}

val NovelSeriesResp.firstNovelCover: String?
    get() {
        val first = novel_series_first_novel ?: novels?.firstOrNull()
        if (first?.visible == false || first?.is_muted == true) return null
        val urls = first?.image_urls
        return urls?.medium?.takeIf(String::isNotBlank) ?: urls?.squareCover()
    }

internal fun NovelSeriesResp.toDetailInfo(): SeriesDetailInfo = SeriesDetailInfo(
    coverUrl = firstNovelCover,
    caption = novel_series_detail?.caption,
    isConcluded = novel_series_detail?.is_concluded,
    totalChars = novel_series_detail?.total_character_count ?: 0,
    updatedAt = novel_series_latest_novel?.create_date,
)

internal fun IllustSeriesResp.toDetailInfo(): SeriesDetailInfo = SeriesDetailInfo(
    coverUrl = (illust_series_first_illust ?: illusts?.firstOrNull())
        ?.takeIf { it.visible != false && it.is_muted != true }?.cardCoverUrl(),
    caption = illust_series_detail?.caption,
    isConcluded = illust_series_detail?.is_concluded,
    updatedAt = illust_series_latest_illust?.create_date,
)

/** 按最近访问淘汰，时效从写入算起，频繁浏览不会让连载信息永久有效。 */
internal class SeriesDetailCache(
    private val maxEntries: Int = 128,
    private val ttlMillis: Long = 15 * 60_000L,
    private val nowMillis: () -> Long = { System.nanoTime() / 1_000_000L },
) {
    init {
        require(maxEntries > 0 && ttlMillis > 0)
    }

    inner class CachedDetail(val info: SeriesDetailInfo) {
        private val writtenAt = nowMillis()
        val isFresh get() = nowMillis() - writtenAt < ttlMillis
    }

    private val infos = object : LinkedHashMap<Long, CachedDetail>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, CachedDetail>?) = size > maxEntries
    }
    private val inFlight = mutableMapOf<Long, Deferred<SeriesDetailInfo?>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Synchronized
    fun put(seriesId: Long, info: SeriesDetailInfo): SeriesDetailInfo {
        // 详情页的显式写入优先，即使随后被淘汰，旧预取也不能重新写回。
        inFlight.remove(seriesId)
        infos[seriesId] = CachedDetail(info)
        return info
    }

    @Synchronized
    fun entry(seriesId: Long): CachedDetail? = infos[seriesId]

    fun get(seriesId: Long): SeriesDetailInfo? = entry(seriesId)?.takeIf { it.isFresh }?.info

    suspend fun getOrFetch(
        seriesId: Long,
        forceRefresh: Boolean = false,
        fetcher: suspend () -> SeriesDetailInfo?,
    ): SeriesDetailInfo? {
        // 锁内只登记任务，锁外启动。共享请求不随单个等待者取消。
        val pending = synchronized(this) {
            if (!forceRefresh) get(seriesId)?.let { return it }
            inFlight.getOrPut(seriesId) {
                scope.async(start = CoroutineStart.LAZY) {
                    val owner = coroutineContext.job
                    try {
                        val result = fetcher()
                        synchronized(this@SeriesDetailCache) {
                            if (inFlight[seriesId] !== owner) infos[seriesId]?.info
                            else result?.let { put(seriesId, it) }
                        }
                    } finally {
                        synchronized(this@SeriesDetailCache) {
                            if (inFlight[seriesId] === owner) inFlight.remove(seriesId)
                        }
                    }
                }
            }
        }
        return pending.await()
    }
}
