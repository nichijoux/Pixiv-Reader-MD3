package com.pixiv.reader.feature.user.data

import com.google.gson.GsonBuilder
import com.pixiv.reader.core.common.model.BackupHistoryItem
import com.pixiv.reader.core.common.model.BackupReadLaterItem
import com.pixiv.reader.core.common.model.BackupReadingProgressItem
import com.pixiv.reader.core.common.model.BackupSearchHistoryItem
import com.pixiv.reader.core.common.model.LocalBackupDocument
import com.pixiv.reader.core.common.model.checkedV1
import com.pixiv.reader.core.common.model.portablePreferences
import com.pixiv.reader.core.common.model.projectPayloads
import com.pixiv.reader.core.common.model.validHistory
import com.pixiv.reader.core.common.model.validLater
import com.pixiv.reader.core.common.model.validProgress
import com.pixiv.reader.core.common.model.validSearch
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.database.entity.ReadLaterEntity
import com.pixiv.reader.core.database.entity.ReadingProgressEntity
import com.pixiv.reader.core.database.entity.SearchHistoryEntity

object BackupCodec {
    private val gson = GsonBuilder().setPrettyPrinting().create()

    fun encode(doc: LocalBackupDocument): String =
        gson.toJson(doc.checkedV1().projectPayloads().copy(preferences = doc.preferences?.portablePreferences()))

    fun decode(json: String): LocalBackupDocument {
        val parsed = gson.fromJson(json, LocalBackupDocument::class.java)
            ?: throw IllegalArgumentException("empty_backup")
        return parsed.checkedV1().projectPayloads()
    }

    fun BrowseHistoryEntity.toBackupItem() = BackupHistoryItem(
        targetType = targetType,
        targetId = targetId,
        title = title,
        coverUrl = coverUrl,
        payloadJson = payloadJson,
        viewedAt = viewedAt,
    )

    fun BackupHistoryItem.toEntityOrNull(): BrowseHistoryEntity? = validHistory()?.let { row ->
        BrowseHistoryEntity(
            targetType = requireNotNull(row.targetType),
            targetId = row.targetId,
            title = row.title,
            coverUrl = row.coverUrl,
            payloadJson = row.payloadJson,
            viewedAt = row.viewedAt,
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

    fun BackupReadLaterItem.toEntityOrNull(): ReadLaterEntity? = validLater()?.let { row ->
        ReadLaterEntity(
            targetType = requireNotNull(row.targetType),
            targetId = row.targetId,
            title = row.title,
            coverUrl = row.coverUrl,
            payloadJson = row.payloadJson,
            addedAt = row.addedAt,
        )
    }

    fun SearchHistoryEntity.toBackupItem() = BackupSearchHistoryItem(
        keyword = keyword,
        searchedAt = searchedAt,
    )

    fun BackupSearchHistoryItem.toEntityOrNull(): SearchHistoryEntity? = validSearch()?.let { row ->
        SearchHistoryEntity(
            keyword = requireNotNull(row.keyword),
            searchedAt = row.searchedAt,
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

    fun BackupReadingProgressItem.toEntityOrNull(): ReadingProgressEntity? = validProgress()?.let { row ->
        ReadingProgressEntity(
            novelId = row.novelId,
            seriesId = row.seriesId,
            title = row.title,
            coverUrl = row.coverUrl,
            chapterOrder = row.chapterOrder,
            charOffset = row.charOffset,
            percentage = row.percentage,
            updatedAt = row.updatedAt,
            sourceKey = "",
        )
    }
}
