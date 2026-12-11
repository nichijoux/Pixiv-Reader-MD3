package com.pixiv.reader.feature.user.data

import android.content.Context
import android.net.Uri
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.dao.ReadLaterDao
import com.pixiv.reader.core.database.dao.ReadingProgressDao
import com.pixiv.reader.core.database.dao.SearchHistoryDao
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.feature.user.data.BackupCodec.toBackupItem
import com.pixiv.reader.feature.user.data.BackupCodec.toEntityOrNull
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedReader
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class BackupSummary(
    val historyCount: Int,
    val readLaterCount: Int,
    val searchHistoryCount: Int,
    val readingProgressCount: Int,
) {
    val totalRecords: Int get() = historyCount + readLaterCount + searchHistoryCount + readingProgressCount
}

@Singleton
class LocalDataBackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val userPreferences: UserPreferences,
    private val browseHistoryDao: BrowseHistoryDao,
    private val readLaterDao: ReadLaterDao,
    private val searchHistoryDao: SearchHistoryDao,
    private val readingProgressDao: ReadingProgressDao,
) {

    suspend fun exportToUri(uri: Uri, appVersion: String): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs = userPreferences.exportBackupSnapshot()
            val history = browseHistoryDao.getAll().map { it.toBackupItem() }
            val readLater = readLaterDao.getAll().map { it.toBackupItem() }
            val searches = searchHistoryDao.getAll().map { it.toBackupItem() }
            val progress = readingProgressDao.getAllOnline().map { it.toBackupItem() }

            val doc = LocalBackupDocument(
                schemaVersion = LocalBackupDocument.CURRENT_SCHEMA_VERSION,
                appVersion = appVersion,
                exportedAt = System.currentTimeMillis(),
                preferences = prefs,
                browseHistory = history,
                readLater = readLater,
                searchHistory = searches,
                readingProgress = progress,
            )
            val json = BackupCodec.encode(doc)
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(json.toByteArray(Charsets.UTF_8))
                out.flush()
            } ?: error("open_output_failed")

            BackupSummary(
                historyCount = history.size,
                readLaterCount = readLater.size,
                searchHistoryCount = searches.size,
                readingProgressCount = progress.size,
            )
        }
    }

    suspend fun importFromUri(uri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
            } ?: error("open_input_failed")
            val doc = BackupCodec.decode(raw)

            doc.preferences?.let { userPreferences.importBackupSnapshot(it) }

            val historyEntities = doc.browseHistory.orEmpty().mapNotNull { it.toEntityOrNull() }
            for (entity in historyEntities) {
                browseHistoryDao.replaceTop(entity)
            }

            val readLaterEntities = doc.readLater.orEmpty().mapNotNull { it.toEntityOrNull() }
            for (entity in readLaterEntities) {
                readLaterDao.replaceTop(entity)
            }

            val searchEntities = doc.searchHistory.orEmpty().mapNotNull { it.toEntityOrNull() }
            for (entity in searchEntities) {
                searchHistoryDao.replaceTop(entity)
            }

            val progressEntities = doc.readingProgress.orEmpty().mapNotNull { it.toEntityOrNull() }
            if (progressEntities.isNotEmpty()) {
                val merged = progressEntities.filter { incoming ->
                    val existing = readingProgressDao.getByNovel(incoming.novelId, "")
                    existing == null || incoming.updatedAt >= existing.updatedAt
                }
                if (merged.isNotEmpty()) readingProgressDao.upsertAll(merged)
            }

            BackupSummary(
                historyCount = historyEntities.size,
                readLaterCount = readLaterEntities.size,
                searchHistoryCount = searchEntities.size,
                readingProgressCount = progressEntities.size,
            )
        }
    }
}
