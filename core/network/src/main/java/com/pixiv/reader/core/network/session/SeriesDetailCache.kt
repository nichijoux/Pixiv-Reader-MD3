package com.pixiv.reader.core.network.session

import com.pixiv.api.model.NovelSeriesResp
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async

data class SeriesDetailInfo(
    val coverUrl: String?,
    val caption: String?,
    val isConcluded: Boolean?,
    val totalChars: Int = 0,
    val updatedAt: String? = null,
)

fun NovelSeriesResp.toDetailInfo(): SeriesDetailInfo = SeriesDetailInfo(
    coverUrl = novel_series_first_novel?.image_urls?.medium
        ?: novel_series_first_novel?.image_urls?.square_medium,
    caption = novel_series_detail?.caption,
    isConcluded = novel_series_detail?.is_concluded,
    totalChars = novel_series_detail?.total_character_count ?: 0,
    updatedAt = novel_series_latest_novel?.create_date,
)

/**
 * 系列详情进程级缓存：列表项不返回封面/简介/连载状态/总字数，逐个调 getNovelSeries 开销大。
 * in-flight 去重：同一 seriesId 并发只发一次网络调用；重启失效（封面可能变，会话级足够）。
 */
@Singleton
class SeriesDetailCache @Inject constructor() {

    private val infos = ConcurrentHashMap<Long, SeriesDetailInfo>()

    private val inFlight = mutableMapOf<Long, Deferred<SeriesDetailInfo?>>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun get(seriesId: Long): SeriesDetailInfo? = infos[seriesId]

    /**
     * 未命中时同一 seriesId 并发只发一次 [fetcher]；结果在缓存自身作用域写回内存层，
     * 与调用方生命周期无关。
     *
     * 以 [CoroutineStart.LAZY] 创建：先注册 in-flight 再 await，消除「检查后启动」窗口内的重复网络请求。
     */
    suspend fun getOrFetch(seriesId: Long, fetcher: suspend () -> SeriesDetailInfo?): SeriesDetailInfo? {
        infos[seriesId]?.let { return it }
        // 只在锁内登记任务，网络请求由 await 在锁外启动。先写缓存再撤销登记。
        val pending = synchronized(inFlight) {
            infos[seriesId]?.let { return it }
            inFlight.getOrPut(seriesId) {
                scope.async(start = CoroutineStart.LAZY) {
                    try {
                        fetcher()?.also { infos[seriesId] = it }
                    } finally {
                        synchronized(inFlight) { inFlight.remove(seriesId) }
                    }
                }
            }
        }
        return pending.await()
    }
}
