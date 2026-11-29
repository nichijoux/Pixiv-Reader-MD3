package com.pixiv.reader.core.network.download

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pixiv.reader.core.database.entity.DownloadEntryEntity

/**
 * 批量下载用户作品配置契约（使用 Gson JsonObject 显式键序列化，零反射、免受 R8 混淆影响且纯 JVM 可单测）。
 * 首期范围：静态插画 + 漫画 + 单篇小说；[maxPerCategory] 为每类满足筛选条件后的最大条数。
 */
data class BatchDownloadSpec(
    val targetUserId: Long,
    val targetUserName: String,
    val targetUserAvatarUrl: String? = null,
    val includeIllust: Boolean = true,
    val includeManga: Boolean = true,
    val includeNovel: Boolean = true,
    val novelFormat: String = DownloadEntryEntity.FORMAT_EPUB,
    val maxPerCategory: Int = DEFAULT_MAX_PER_CATEGORY,
    val skipExisting: Boolean = true,
    val excludeR18: Boolean = false,
    val unmeteredOnly: Boolean = true,
) {
    val hasAnyCategory: Boolean
        get() = includeIllust || includeManga || includeNovel

    fun enabledPhases(): List<String> = buildList {
        if (includeIllust) add("illust")
        if (includeManga) add("manga")
        if (includeNovel) add("novel")
    }

    fun toJson(): String = JsonObject().apply {
        addProperty("targetUserId", targetUserId)
        addProperty("targetUserName", targetUserName)
        if (targetUserAvatarUrl != null) addProperty("targetUserAvatarUrl", targetUserAvatarUrl)
        addProperty("includeIllust", includeIllust)
        addProperty("includeManga", includeManga)
        addProperty("includeNovel", includeNovel)
        addProperty("novelFormat", novelFormat)
        addProperty("maxPerCategory", maxPerCategory)
        addProperty("skipExisting", skipExisting)
        addProperty("excludeR18", excludeR18)
        addProperty("unmeteredOnly", unmeteredOnly)
    }.toString()

    companion object {
        const val DEFAULT_MAX_PER_CATEGORY = 20
        val PRESET_LIMITS: List<Int> = listOf(20, 50, 100)

        fun fromJson(raw: String): BatchDownloadSpec? = runCatching {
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
                maxPerCategory = obj.optInt("maxPerCategory", DEFAULT_MAX_PER_CATEGORY),
                skipExisting = obj.optBoolean("skipExisting", true),
                excludeR18 = obj.optBoolean("excludeR18", false),
                unmeteredOnly = obj.optBoolean("unmeteredOnly", true),
            )
        }.getOrNull()

        private fun JsonObject.optString(key: String, default: String): String =
            get(key)?.takeIf { !it.isJsonNull }?.asString ?: default

        private fun JsonObject.optBoolean(key: String, default: Boolean): Boolean =
            get(key)?.takeIf { !it.isJsonNull }?.asBoolean ?: default

        private fun JsonObject.optInt(key: String, default: Int): Int =
            get(key)?.takeIf { !it.isJsonNull }?.asInt ?: default
    }
}

sealed interface BatchStartResult {
    data class Started(val batchId: Long) : BatchStartResult
    data class AlreadyActive(val batchId: Long) : BatchStartResult
    data object NotLoggedIn : BatchStartResult
    data object EmptySelection : BatchStartResult
    data class Failed(val reason: String) : BatchStartResult
}

/** 跨模块批量下载启动/控制契约：由 `:app` 组合根实现并经 Hilt 绑定，供 `:feature:user` 调用。 */
interface BatchDownloadLauncher {
    suspend fun start(spec: BatchDownloadSpec): BatchStartResult
    suspend fun cancel(batchId: Long, requireCurrentAccount: Boolean = true)
    suspend fun retryFailed(batchId: Long): Boolean
    suspend fun resumePaused(batchId: Long): Boolean
    suspend fun dismiss(batchId: Long)
    suspend fun reconcileOnStartup()
    suspend fun onSessionInvalidated(accountId: Long, explicitLogout: Boolean)
}
