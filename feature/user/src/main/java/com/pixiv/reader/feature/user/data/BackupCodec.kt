package com.pixiv.reader.feature.user.data

import com.google.gson.GsonBuilder
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.database.entity.SearchHistoryEntity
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

object BackupCodec {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    fun encode(doc: LocalBackupDocument): String = gson.toJson(doc)

    fun decode(json: String): LocalBackupDocument {
        val parsed = gson.fromJson(json, LocalBackupDocument::class.java)
            ?: throw IllegalArgumentException("empty_backup")
        require(parsed.schemaVersion in 1..LocalBackupDocument.CURRENT_SCHEMA_VERSION) {
            "unsupported_schema_${parsed.schemaVersion}"
        }
        return parsed.copy(
            browseHistory = parsed.browseHistory?.filterNotNull(),
            readLater = parsed.readLater?.filterNotNull(),
            searchHistory = parsed.searchHistory?.filterNotNull(),
            readingProgress = parsed.readingProgress?.filterNotNull(),
        )
    }

    fun BrowseHistoryEntity.toBackupItem() = BackupHistoryItem(
        targetType = targetType,
        targetId = targetId,
        title = title,
        coverUrl = coverUrl,
        payloadJson = payloadJson,
        viewedAt = viewedAt,
    )

    fun BackupHistoryItem.toEntityOrNull(): BrowseHistoryEntity? {
        val type = targetType?.trim().orEmpty()
        if (type.isEmpty() || targetId <= 0L) return null
        return BrowseHistoryEntity(
            id = 0L,
            targetType = type,
            targetId = targetId,
            title = title,
            coverUrl = coverUrl,
            payloadJson = payloadJson,
            viewedAt = viewedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
        )
    }

    fun ReadLaterEntity.toBackupItem() = BackupReadLaterItem(
        targetType = targetType,
        targetId = targetId,
        title = title,
        coverUrl = coverUrl,
        payloadJson = payloadJson,
        addedAt = addedAt,
    )

    fun BackupReadLaterItem.toEntityOrNull(): ReadLaterEntity? {
        val type = targetType?.trim().orEmpty()
        if (type.isEmpty() || targetId <= 0L) return null
        return ReadLaterEntity(
            id = 0L,
            targetType = type,
            targetId = targetId,
            title = title,
            coverUrl = coverUrl,
            payloadJson = payloadJson,
            addedAt = addedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
        )
    }

    fun SearchHistoryEntity.toBackupItem() = BackupSearchHistoryItem(
        keyword = keyword,
        searchedAt = searchedAt,
    )

    fun BackupSearchHistoryItem.toEntityOrNull(): SearchHistoryEntity? {
        val kw = keyword?.trim().orEmpty()
        if (kw.isEmpty()) return null
        return SearchHistoryEntity(
            id = 0L,
            keyword = kw,
            searchedAt = searchedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
        )
    }

    fun ReadingProgressEntity.toBackupItem() = BackupReadingProgressItem(
        novelId = novelId,
        seriesId = seriesId,
        title = title,
        coverUrl = coverUrl,
        chapterOrder = chapterOrder,
        charOffset = charOffset,
        percentage = percentage,
        updatedAt = updatedAt,
    )

    fun BackupReadingProgressItem.toEntityOrNull(): ReadingProgressEntity? {
        if (novelId <= 0L) return null
        return ReadingProgressEntity(
            novelId = novelId,
            seriesId = seriesId.coerceAtLeast(0L),
            title = title,
            coverUrl = coverUrl,
            chapterOrder = chapterOrder.coerceAtLeast(0),
            charOffset = charOffset.coerceAtLeast(0),
            percentage = percentage.coerceIn(0, 100),
            updatedAt = updatedAt.takeIf { it > 0L } ?: System.currentTimeMillis(),
            sourceKey = "",
        )
    }
}
