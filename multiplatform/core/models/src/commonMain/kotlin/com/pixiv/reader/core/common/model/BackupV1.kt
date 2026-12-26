package com.pixiv.reader.core.common.model

import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot

// v1 的字段名直接作为 JSON 键。旧文档可缺字段，空记录在各端入库前过滤。
sealed interface BackupRecord {
    val targetType: String?
    val targetId: Long
    val title: String?
    val coverUrl: String?
    val payloadJson: String?
    val timestamp: Long
    val key get() = requireNotNull(targetType).storedKey(targetId)
}

data class BackupHistoryItem(
    override val targetType: String? = null,
    override val targetId: Long = 0L,
    override val title: String? = null,
    override val coverUrl: String? = null,
    override val payloadJson: String? = null,
    val viewedAt: Long = 0L,
) : BackupRecord {
    override val timestamp get() = viewedAt
}

data class BackupReadLaterItem(
    override val targetType: String? = null,
    override val targetId: Long = 0L,
    override val title: String? = null,
    override val coverUrl: String? = null,
    override val payloadJson: String? = null,
    val addedAt: Long = 0L,
) : BackupRecord {
    override val timestamp get() = addedAt
}

data class BackupSearchHistoryItem(
    val keyword: String? = null,
    val searchedAt: Long = 0L,
)

data class BackupReadingProgressItem(
    val novelId: Long = 0L,
    val seriesId: Long = 0L,
    val title: String? = null,
    val coverUrl: String? = null,
    val chapterOrder: Int = 0,
    val charOffset: Int = 0,
    val percentage: Int = 0,
    val updatedAt: Long = 0L,
)

data class LocalBackupDocument(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val appVersion: String? = null,
    val exportedAt: Long = 0L,
    val preferences: PreferencesBackupSnapshot? = null,
    val browseHistory: List<BackupHistoryItem>? = null,
    val readLater: List<BackupReadLaterItem>? = null,
    val searchHistory: List<BackupSearchHistoryItem>? = null,
    val readingProgress: List<BackupReadingProgressItem>? = null,
) {
    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

// 桌面 v1 和 Android 浏览历史使用扁平字段，Android 稍后再看的插画则是完整 Illust。
data class BackupCard(
    val id: Long = 0, val title: String? = null, val coverUrl: String? = null, val kind: String? = null,
    val width: Int = 0, val height: Int = 0, val pageCount: Int = 1, val originalUrls: List<String>? = null,
    val authorId: Long = 0, val authorName: String? = null, val authorAvatarUrl: String? = null,
    val publishDate: String? = null, val seriesTitle: String? = null, val seriesId: Long? = null,
    val favoriteCount: Int? = null, val bookmarks: Int = 0, val wordCount: Int = 0, val tags: List<String>? = null,
    val serverMuted: Boolean = false, val isR18: Boolean = false, val isAi: Boolean = false,
)
