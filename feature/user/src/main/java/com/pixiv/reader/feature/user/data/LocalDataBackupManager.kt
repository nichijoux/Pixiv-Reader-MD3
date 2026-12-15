package com.pixiv.reader.feature.user.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.pixiv.reader.core.database.PixivDatabase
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

// 同键备份只比较最新一条，时间相同保留本地快照，避免导入顺序影响结果。
internal fun <T, K> List<T>.newerRecords(
    local: Map<K, Long>,
    key: (T) -> K,
    timestamp: (T) -> Long,
): List<T> = groupingBy(key).reduce { _, previous, next ->
    if (timestamp(next) > timestamp(previous)) next else previous
}.filter { (id, item) -> timestamp(item) > (local[id] ?: Long.MIN_VALUE) }.values.toList()

@Singleton
class LocalDataBackupManager @Inject constructor(
    @param:ApplicationContext private val context: Context,
    private val userPreferences: UserPreferences,
    private val database: PixivDatabase,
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
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }

    suspend fun importFromUri(uri: Uri): Result<BackupSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val raw = context.contentResolver.openInputStream(uri)?.use { stream ->
                BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).readText()
            } ?: error("open_input_failed")
            val doc = BackupCodec.decode(raw)

            val historyEntities = doc.browseHistory.orEmpty().mapNotNull { it.toEntityOrNull() }
            val readLaterEntities = doc.readLater.orEmpty().mapNotNull { it.toEntityOrNull() }
            val searchEntities = doc.searchHistory.orEmpty().mapNotNull { it.toEntityOrNull() }
            val progressEntities = doc.readingProgress.orEmpty().mapNotNull { it.toEntityOrNull() }

            database.withTransaction {
                if (historyEntities.isNotEmpty()) {
                    val local = browseHistoryDao.latestTimestamps().associate { (it.targetType to it.targetId) to it.timestamp }
                    historyEntities.newerRecords(local, { it.targetType to it.targetId }, { it.viewedAt })
                        .forEach { browseHistoryDao.replaceTop(it) }
                }
                if (readLaterEntities.isNotEmpty()) {
                    val local = readLaterDao.latestTimestamps().associate { (it.targetType to it.targetId) to it.timestamp }
                    readLaterEntities.newerRecords(local, { it.targetType to it.targetId }, { it.addedAt })
                        .forEach { readLaterDao.replaceTop(it) }
                }
                if (searchEntities.isNotEmpty()) {
                    val local = searchHistoryDao.getAll().groupBy { it.keyword }
                        .mapValues { (_, rows) -> rows.maxOf { it.searchedAt } }
                    searchEntities.newerRecords(local, { it.keyword }, { it.searchedAt })
                        .forEach { searchHistoryDao.replaceTop(it) }
                }
                if (progressEntities.isNotEmpty()) readingProgressDao.mergeOnlineProgress(progressEntities)
                doc.preferences?.let { userPreferences.importBackupSnapshot(it) }
            }

            BackupSummary(
                historyCount = historyEntities.size,
                readLaterCount = readLaterEntities.size,
                searchHistoryCount = searchEntities.size,
                readingProgressCount = progressEntities.size,
            )
        }.onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }
    }
}
