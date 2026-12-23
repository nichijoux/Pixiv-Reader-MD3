package com.pixiv.reader.desktop.data

import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot

data class BackupHistoryItem(
    val targetType: String? = null,
    val targetId: Long = 0L,
    val title: String? = null,
    val coverUrl: String? = null,
    val payloadJson: String? = null,
    val viewedAt: Long = 0L,
)

data class BackupReadLaterItem(
    val targetType: String? = null,
    val targetId: Long = 0L,
    val title: String? = null,
    val coverUrl: String? = null,
    val payloadJson: String? = null,
    val addedAt: Long = 0L,
)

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
