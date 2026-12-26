package com.pixiv.reader.core.download

import com.pixiv.reader.core.common.model.BatchProgress
import com.pixiv.reader.core.common.model.BatchStage
import com.pixiv.reader.core.common.model.BatchIssue
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pixiv.reader.core.common.model.DEFAULT_BATCH_LIMIT
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.network.util.optBoolean
import com.pixiv.reader.core.network.util.optInt
import com.pixiv.reader.core.network.util.optString

// 保留已入队任务的显式字段名及缺省值，不依赖反射和混淆后的属性名。
fun BatchDownloadSpec.toJson(): String = JsonObject().apply {
    addProperty("targetUserId", targetUserId)
    addProperty("targetUserName", targetUserName)
    if (targetUserAvatarUrl != null) addProperty("targetUserAvatarUrl", targetUserAvatarUrl)
    addProperty("includeIllust", options.includeIllust)
    addProperty("includeManga", options.includeManga)
    addProperty("includeNovel", options.includeNovel)
    addProperty("novelFormat", options.novelFormat)
    addProperty("maxPerCategory", options.maxPerCategory)
    addProperty("skipExisting", options.skipExisting)
    addProperty("excludeR18", options.excludeR18)
    addProperty("unmeteredOnly", options.unmeteredOnly)
}.toString()

fun BatchDownloadSpec.Companion.fromJson(raw: String): BatchDownloadSpec? = runCatching {
    val obj = JsonParser.parseString(raw).asJsonObject
    BatchDownloadSpec(
        targetUserId = obj.get("targetUserId").asLong,
        targetUserName = obj.optString("targetUserName", ""),
        targetUserAvatarUrl = obj.optString("targetUserAvatarUrl", "").takeIf { it.isNotEmpty() },
        includeIllust = obj.optBoolean("includeIllust", true),
        includeManga = obj.optBoolean("includeManga", true),
        includeNovel = obj.optBoolean("includeNovel", true),
        novelFormat = obj.optString("novelFormat", DownloadEntryEntity.FORMAT_EPUB)
            .ifBlank { DownloadEntryEntity.FORMAT_EPUB },
        maxPerCategory = obj.optInt("maxPerCategory", DEFAULT_BATCH_LIMIT),
        skipExisting = obj.optBoolean("skipExisting", true),
        excludeR18 = obj.optBoolean("excludeR18", false),
        unmeteredOnly = obj.optBoolean("unmeteredOnly", true),
    )
}.getOrNull()

fun BatchDownloadEntity.progress() = BatchProgress(
    id = id,
    targetUserId = targetUserId,
    targetUserName = targetUserName,
    targetUserAvatarUrl = targetUserAvatarUrl,
    unmeteredOnly = BatchDownloadSpec.fromJson(configJson)?.options?.unmeteredOnly != false,
    status = BatchStage.entries.firstOrNull { it.name.equals(status, ignoreCase = true) } ?: BatchStage.FAILED,
    discoveredCount = discoveredCount,
    completedCount = completedCount,
    skippedCount = skippedCount,
    failedCount = failedCount,
    currentItemTitle = currentItemTitle,
    lastErrorCode = BatchIssue.entries.firstOrNull { it.name == lastErrorCode },
)

class BatchPublication(
    val id: Long,
    val commit: suspend (DownloadEntryEntity) -> Unit,
)

fun interface BatchNovelExporter {
    suspend fun export(novelId: Long, format: String, batch: BatchPublication)
}

class SafExportPermissionException(message: String, cause: Throwable? = null) :
    IllegalStateException(message, cause)

interface BatchDownloadLauncher {
    suspend fun start(spec: BatchDownloadSpec): BatchStartResult
    suspend fun cancel(batchId: Long, requireCurrentAccount: Boolean = true)
    suspend fun retryFailed(batchId: Long): Boolean
    suspend fun resumePaused(batchId: Long): Boolean
    suspend fun dismiss(batchId: Long)
    suspend fun reconcileOnStartup()
    suspend fun onSessionInvalidated(accountId: Long, explicitLogout: Boolean)
}
