package com.pixiv.reader.feature.novel.data

import androidx.work.OneTimeWorkRequest
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.workDataOf
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.download.DownloadQueue
import com.pixiv.reader.core.download.NovelRetryRequestFactory
import com.google.gson.JsonParser
import org.json.JSONArray
import org.json.JSONObject

internal object NovelExportQueue : NovelRetryRequestFactory {
    override fun build(entry: DownloadEntryEntity, ownerUid: Long): OneTimeWorkRequest? {
        val format = NovelExportFormat.entries.firstOrNull { it.name == entry.format } ?: return null
        val seriesId = if (entry.scopeKey.isEmpty()) {
            null
        } else {
            if (entry.scopeKey != "series" && partialChapterIds(entry) == null) return null
            entry.seriesId?.takeIf { it > 0L } ?: return null
        }
        return requestForScope(ownerUid, entry.targetId, seriesId, entry.scopeKey, format)
    }

    internal fun partialChapterIds(entry: DownloadEntryEntity): List<Long>? {
        val seriesId = entry.seriesId?.takeIf { it > 0L } ?: return null
        val ids = retryChapterIds(entry.payloadJson) ?: return null
        return ids.takeIf { entry.scopeKey == LEGACY_PARTIAL_SCOPE || entry.scopeKey == novelScopeKey(seriesId, ids) }
    }

    // 分册清单不可用时保留失败记录，避免空清单退化成整系列下载。
    internal fun retryChapterIds(payload: String?): List<Long>? {
        if (payload == null) return null
        return runCatching {
            val ids = JsonParser.parseString(payload).asJsonObject.getAsJsonArray(NovelExportWorker.KEY_CHAPTER_IDS)
            ids.map {
                val number = it.asJsonPrimitive
                require(number.isNumber)
                number.asString.toLong().also { id -> require(id > 0L) }
            }.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    fun pendingEntry(
        novelId: Long,
        seriesId: Long?,
        chapterIds: List<Long>,
        format: NovelExportFormat,
        title: String?,
        coverUrl: String?,
        seriesTitle: String?,
        authorName: String?,
        authorAvatarUrl: String?,
        wordCount: Int,
        favoriteCount: Int,
        publishDate: String?,
    ): DownloadEntryEntity = DownloadEntryEntity(
        targetId = novelId,
        targetType = "novel",
        title = title?.let { "$it（${format.name}）" },
        coverUrl = coverUrl,
        format = format.name,
        scopeKey = novelScopeKey(seriesId, chapterIds.takeIf { it.isNotEmpty() }),
        seriesId = seriesId?.takeIf { it > 0L },
        seriesTitle = seriesTitle,
        authorName = authorName,
        authorAvatarUrl = authorAvatarUrl,
        wordCount = wordCount,
        favoriteCount = favoriteCount,
        publishDate = publishDate,
        payloadJson = chapterIds.takeIf { it.isNotEmpty() }?.let(::partialChaptersPayload),
    )

    /** 复合主键 tag 与下载管理页取消逻辑共用，须保持一致。 */
    fun buildRequest(
        ownerUid: Long,
        novelId: Long,
        seriesId: Long?,
        chapterIds: List<Long>,
        format: NovelExportFormat,
    ): OneTimeWorkRequest = requestForScope(ownerUid, novelId, seriesId, novelScopeKey(seriesId, chapterIds), format)

    private fun requestForScope(
        ownerUid: Long,
        novelId: Long,
        seriesId: Long?,
        scopeKey: String,
        format: NovelExportFormat,
    ): OneTimeWorkRequest {
        return OneTimeWorkRequestBuilder<NovelExportWorker>()
            .setInputData(exportInput(novelId, seriesId, scopeKey, format))
            .setConstraints(DownloadQueue.networkConstraints())
            .addTag(DownloadQueue.workTag("novel", novelId, format.name, scopeKey))
            .addTag(DownloadQueue.ownerTag(ownerUid))
            .build()
    }

    // WorkManager 输入上限为 10 KiB，分册清单只存入队时写入的 Room 快照。
    internal fun exportInput(
        novelId: Long,
        seriesId: Long?,
        scopeKey: String,
        format: NovelExportFormat,
    ) = workDataOf(
        NovelExportWorker.KEY_NOVEL_ID to novelId,
        NovelExportWorker.KEY_FORMAT to format.name,
        NovelExportWorker.KEY_SERIES_ID to (seriesId ?: 0L),
        NovelExportWorker.KEY_PARTIAL to (scopeKey.isNotEmpty() && scopeKey != "series"),
        NovelExportWorker.KEY_SCOPE to scopeKey,
    )

    private fun partialChaptersPayload(chapterIds: List<Long>): String = JSONObject()
        .put(NovelExportWorker.KEY_CHAPTER_IDS, JSONArray(chapterIds))
        .toString()
}
