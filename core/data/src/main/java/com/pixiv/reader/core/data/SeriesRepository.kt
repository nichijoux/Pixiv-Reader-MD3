package com.pixiv.reader.core.data

import com.pixiv.api.model.Novel
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.network.feed.mangaSeriesPage
import com.pixiv.reader.core.network.feed.novelSeriesPage
import com.pixiv.reader.core.network.novel.fetchAllSeriesChapters
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow

internal class SeriesCaches(val generation: Long = 0L) {
    // 漫画和小说的系列 ID 分属不同命名空间，缓存和在途请求都不能混用。
    val novelCache = SeriesDetailCache()
    val novels = SeriesDetailLoader(novelCache)
    val mangaCache = SeriesDetailCache()
    val manga = SeriesDetailLoader(mangaCache)
}

@Singleton
class SeriesRepository internal constructor(
    private val api: () -> AppApi,
    private val sessionGeneration: () -> Long,
    private val chapters: suspend (Long) -> List<Novel>,
) {
    @Inject constructor(client: PixivRepository) : this(
        { client.api },
        { client.pixivApi.session.snapshot().generation },
        { fetchAllSeriesChapters(client, it) },
    )

    private var active: SeriesCaches? = null

    // 同账号重新登录也换代。请求发起前固定缓存对象，迟到的响应无法写入新会话。
    @Synchronized
    private fun currentCaches(): SeriesCaches {
        val generation = sessionGeneration()
        return active?.takeIf { it.generation == generation }
            ?: SeriesCaches(generation).also { active = it }
    }

    private suspend fun <T> SeriesCaches.request(fetch: suspend (AppApi) -> T): T {
        // 批量补齐可能在信号量上排队，轮到它时登录账号已切换。
        if (generation != sessionGeneration()) throw CancellationException("Session changed")
        val result = fetch(api())
        currentCoroutineContext().ensureActive()
        if (generation != sessionGeneration()) throw CancellationException("Session changed")
        return result
    }

    suspend fun novel(id: Long, cursor: String? = null) = currentCaches().run {
        request { it.novelSeriesPage(id, cursor) }.also {
            if (cursor == null) novelCache.put(id, it.toDetailInfo())
        }
    }

    suspend fun manga(id: Long, cursor: String? = null) = currentCaches().run {
        request { it.mangaSeriesPage(id, cursor) }.also {
            if (cursor == null) mangaCache.put(id, it.toDetailInfo())
        }
    }

    suspend fun allChapters(id: Long) = chapters(id)

    suspend fun loadNovelInfos(
        ids: List<Long>,
        target: MutableStateFlow<Map<Long, SeriesDetailInfo>>,
        concurrency: Int = 6,
        forceRefresh: Boolean = false,
    ) = currentCaches().run {
        novels.backfillInfos(target, ids, concurrency, forceRefresh) { id ->
            request { it.novelSeriesPage(id) }.toDetailInfo()
        }
    }

    suspend fun loadMangaCovers(ids: List<Long>, target: MutableStateFlow<Map<Long, String>>) =
        currentCaches().run {
            manga.backfillInto(target, ids, select = { it.coverUrl?.takeIf(String::isNotBlank) }) { id ->
                request { it.mangaSeriesPage(id) }.toDetailInfo()
            }
        }
}
