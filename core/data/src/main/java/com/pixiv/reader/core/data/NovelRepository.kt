package com.pixiv.reader.core.data

import android.content.Context
import androidx.core.net.toUri
import com.google.gson.Gson
import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.model.READING_BATCH
import com.pixiv.reader.core.common.model.recentReadings
import com.pixiv.reader.core.common.model.toCardData
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.dao.ReadingProgressDao
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.network.feed.novelDetail
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.withContext

private fun Context.readable(path: String): Boolean = try {
    if (path.startsWith("content://")) {
        contentResolver.openFileDescriptor(path.toUri(), "r")?.use { true } == true
    } else {
        val file = File(path)
        file.isAbsolute && file.isFile && file.canRead()
    }
} catch (cancel: CancellationException) {
    throw cancel
} catch (_: Exception) {
    false
}

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
fun ReadingProgressDao.readableProgress(context: Context) = observeRecentUnfinished(READING_BATCH).mapLatest { first ->
    withContext(Dispatchers.IO) {
        recentReadings(
            fetch = { offset -> if (offset == 0) first else observeRecentUnfinished(READING_BATCH, offset).first() },
            resolve = { row ->
                row.entry.takeIf { it.sourceKey.isEmpty() || row.localPath?.let(context::readable) == true }
            },
            key = { it.novelId to it.sourceKey },
        )
    }
}

class NovelRepository @Inject constructor(
    @param:ApplicationContext private val context: Context,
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

    fun recentReading() = progress.readableProgress(context)

    suspend fun removeReading(entry: ReadingProgressEntity) = progress.takeReadingProgress(entry)
    suspend fun clearReading() = progress.takeOnlineProgress(null)

    // 撤销期间可能出现新的阅读记录，复用备份合并规则以保留较新的进度。
    suspend fun undoRemoval(snapshot: List<ReadingProgressEntity>) = progress.restoreReadingProgress(snapshot)
}
