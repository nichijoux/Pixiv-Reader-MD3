package com.pixiv.reader.core.data

import com.pixiv.api.model.Novel
import com.pixiv.reader.core.network.AppRequests
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.network.novel.fetchAllSeriesChapters
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

@Singleton
class SeriesRepository internal constructor(
    private val requests: () -> AppRequests,
    private val sessionGeneration: () -> Long,
    private val chapters: suspend (Long) -> List<Novel>,
) {
    @Inject constructor(client: PixivRepository) : this(
        { client.request },
        { client.pixivApi.session.snapshot().generation },
        { fetchAllSeriesChapters(client, it) },
    )

    private var active: SeriesCaches? = null

    // 同账号重新登录也换代。请求发起前固定缓存对象，迟到的响应无法写入新会话。
    @Synchronized
    private fun currentCaches(): SeriesCaches {
        val generation = sessionGeneration()
        return active?.takeIf { it.generation == generation }
            ?: SeriesCaches(generation, requests) { generation == sessionGeneration() }.also { active = it }
    }

    suspend fun novel(id: Long, cursor: String? = null) = currentCaches().novel(id, cursor)
    suspend fun manga(id: Long, cursor: String? = null) = currentCaches().manga(id, cursor)

    suspend fun allChapters(id: Long) = chapters(id)

    suspend fun fillSeries(
        ids: List<Long>,
        target: MutableStateFlow<Map<Long, SeriesDetailInfo>>,
        novel: Boolean = true,
        concurrency: Int = 6,
        forceRefresh: Boolean = false,
    ) = currentCaches().fill(ids, target, novel, concurrency, forceRefresh)
}
