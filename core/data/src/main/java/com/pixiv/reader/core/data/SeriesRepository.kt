package com.pixiv.reader.core.data

import com.pixiv.api.model.NovelSeriesResp
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.network.novel.fetchAllSeriesChapters
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow

internal class SeriesCaches {
    // 漫画和小说的系列 ID 分属不同命名空间，缓存和在途请求都不能混用。
    val novelCache = SeriesDetailCache()
    val novels = SeriesDetailLoader(novelCache)
    val manga = SeriesDetailLoader()
}

@Singleton
class SeriesRepository @Inject constructor(private val client: PixivRepository) {
    private val caches = SeriesCaches()

    suspend fun novel(id: Long) = client.api.getNovelSeries(id)
    suspend fun nextNovelPage(url: String) = client.api.getNextNovelSeriesDetail(url)
    suspend fun manga(id: Long) = client.api.getIllustSeries(id)
    suspend fun nextMangaPage(url: String) = client.api.getNextIllustSeries(url)

    suspend fun allChapters(id: Long) = fetchAllSeriesChapters(client, id, maxPages = 200)

    suspend fun rememberNovel(id: Long, response: NovelSeriesResp) =
        caches.novelCache.getOrFetch(id) { response.toDetailInfo() }

    suspend fun loadNovelInfos(
        ids: List<Long>,
        target: MutableStateFlow<Map<Long, SeriesDetailInfo>>,
        concurrency: Int = 6,
    ) = caches.novels.backfillInfos(target, ids, concurrency) { novel(it).toDetailInfo() }

    suspend fun loadMangaCovers(ids: List<Long>, target: MutableStateFlow<Map<Long, String>>) =
        caches.manga.backfillInto(target, ids, select = { it.coverUrl?.takeIf(String::isNotBlank) }) { id ->
            val response = manga(id)
            val urls = response.illust_series_first_illust?.image_urls
            SeriesDetailInfo(
                coverUrl = urls?.medium ?: urls?.square_medium,
                caption = response.illust_series_detail?.caption,
                isConcluded = response.illust_series_detail?.is_concluded,
                updatedAt = response.illust_series_latest_illust?.create_date,
            )
        }
}
