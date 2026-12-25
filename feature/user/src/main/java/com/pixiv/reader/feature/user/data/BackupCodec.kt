package com.pixiv.reader.feature.user.data

import com.google.gson.GsonBuilder
import com.pixiv.reader.core.common.model.BackupHistoryItem
import com.pixiv.reader.core.common.model.BackupReadLaterItem
import com.pixiv.reader.core.common.model.BackupReadingProgressItem
import com.pixiv.reader.core.common.model.BackupSearchHistoryItem
import com.pixiv.reader.core.common.model.LocalBackupDocument
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.database.entity.SearchHistoryEntity

object BackupCodec {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    fun encode(doc: LocalBackupDocument): String =
        gson.toJson(doc.copy(preferences = doc.preferences?.copy(saucenaoApiKey = null)))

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
            viewedAt = viewedAt.coerceAtLeast(0L),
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
            addedAt = addedAt.coerceAtLeast(0L),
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
            searchedAt = searchedAt.coerceAtLeast(0L),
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
            updatedAt = updatedAt.coerceAtLeast(0L),
            sourceKey = "",
        )
    }
}
