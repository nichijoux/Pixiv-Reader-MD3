package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.common.download.LEGACY_PARTIAL_SCOPE
import com.pixiv.reader.core.common.download.novelScopeKey

import android.content.Context
import com.pixiv.reader.core.common.config.canStartBackgroundWork
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent

import com.pixiv.reader.core.database.dao.DownloadEntryDao
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.common.download.DownloadTarget
import com.pixiv.reader.core.download.DownloadAccountGuard

// 旧 WorkData 直接携带分册，后续版本从 Room 读取。显式范围不匹配时禁止改按整本执行。
internal fun workerScope(
    seriesId: Long?,
    partial: Boolean,
    stored: String?,
    legacyIds: List<Long>?,
): String? {
    if (partial) {
        if (seriesId == null) return null
        return (stored ?: LEGACY_PARTIAL_SCOPE).takeIf { it == LEGACY_PARTIAL_SCOPE || it.startsWith("partial_") }
    }
    if (!legacyIds.isNullOrEmpty()) {
        if (seriesId == null || legacyIds.any { it <= 0L }) return null
        return LEGACY_PARTIAL_SCOPE.takeIf { stored == null || stored == it }
    }
    return novelScopeKey(seriesId, null).takeIf { stored == null || stored == it }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface NovelExportWorkerEntryPoint {
    fun downloadEntryDao(): DownloadEntryDao
    fun downloadAccountGuard(): DownloadAccountGuard
    fun novelExporter(): NovelExporter
}

/** `seriesId > 0` 导出系列，`chapterIds` 非空则仅导出选中分册。 */
class NovelExportWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        if (!applicationContext.canStartBackgroundWork()) return Result.retry()
        val novelId = inputData.getLong(KEY_NOVEL_ID, 0L)
        val seriesId = inputData.getLong(KEY_SERIES_ID, 0L).takeIf { it > 0L }
        // 升级前已排队的任务仍从原输入读取清单。
        val legacyIds = inputData.getLongArray(KEY_CHAPTER_IDS)?.toList()?.takeIf { it.isNotEmpty() }
        val partial = inputData.getBoolean(KEY_PARTIAL, false)
        val format = runCatching {
            NovelExportFormat.valueOf(inputData.getString(KEY_FORMAT) ?: DownloadEntryEntity.FORMAT_TXT)
        }.getOrDefault(NovelExportFormat.TXT)
        if (novelId <= 0L) return Result.failure()
        val entryPoint = EntryPointAccessors.fromApplication(applicationContext, NovelExportWorkerEntryPoint::class.java)
        val scopeKey = workerScope(seriesId, partial, inputData.getString(KEY_SCOPE), legacyIds)
            ?: return Result.failure()
        val target = DownloadTarget("novel", novelId, format.name, scopeKey)
        return entryPoint.downloadAccountGuard().run(tags, target, runAttemptCount) { failure ->
            val chapterIds = if (partial) {
                val dao = entryPoint.downloadEntryDao()
                val entry = dao.get("novel", novelId, format.name, scopeKey)
                    ?: return@run Result.failure()
                if (seriesId == null || entry.seriesId != seriesId || entry.activeBatchId != null) {
                    return@run Result.failure()
                }
                val ids = NovelExportQueue.partialChapterIds(entry)
                if (ids == null) {
                    dao.upsert(entry.copy(status = DownloadEntryEntity.STATUS_FAILED, updatedAt = System.currentTimeMillis()))
                    return@run Result.failure()
                }
                ids
            } else legacyIds
            entryPoint.novelExporter().exportResumable(
                novelId, format, seriesId, chapterIds,
                failure = failure,
                legacyPartial = scopeKey == LEGACY_PARTIAL_SCOPE,
            ).getOrThrow()
            Result.success()
        }
    }

    companion object {
        const val KEY_NOVEL_ID = "novelId"
        const val KEY_SERIES_ID = "seriesId"
        const val KEY_FORMAT = "format"
        const val KEY_CHAPTER_IDS = "chapterIds"
        const val KEY_PARTIAL = "partial"
        const val KEY_SCOPE = "scopeKey"
    }
}
