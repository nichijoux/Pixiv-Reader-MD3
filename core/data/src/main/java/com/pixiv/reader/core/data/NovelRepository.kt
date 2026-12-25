package com.pixiv.reader.core.data

import com.google.gson.Gson
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.dao.ReadingProgressDao
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.network.feed.novelDetail
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject

class NovelRepository @Inject constructor(
    private val client: PixivRepository,
    private val progress: ReadingProgressDao,
    private val history: BrowseHistoryDao,
) {
    private val gson = Gson()

    suspend fun detail(id: Long) = client.api.novelDetail(id)

    suspend fun recordVisit(novel: Novel) = history.replaceTop(
        BrowseHistoryEntity(
            targetType = "novel",
            targetId = novel.id,
            title = novel.title,
            coverUrl = novel.image_urls?.medium ?: novel.image_urls?.square_medium,
            payloadJson = gson.toJson(novel.toCardData().copy(isFavorite = false)),
        ),
    )

    suspend fun onlineProgress(id: Long) = progress.getByNovel(id)

    fun recentReading() = progress.observeRecentUnfinished(limit = 20)

    suspend fun removeReading(entry: ReadingProgressEntity) = progress.takeReadingProgress(entry)
    suspend fun clearReading() = progress.takeOnlineProgress(null)

    // 撤销期间可能出现新的阅读记录，复用备份合并规则以保留较新的进度。
    suspend fun undoRemoval(snapshot: List<ReadingProgressEntity>) = progress.restoreReadingProgress(snapshot)
}
