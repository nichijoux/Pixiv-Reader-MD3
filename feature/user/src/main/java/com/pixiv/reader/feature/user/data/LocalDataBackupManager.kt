package com.pixiv.reader.feature.user.data

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.pixiv.reader.core.common.model.LocalBackupDocument
import com.pixiv.reader.core.common.model.StoredCategory
import com.pixiv.reader.core.common.model.newerRecords
import com.pixiv.reader.core.common.model.storedKey
import com.pixiv.reader.core.database.PixivDatabase
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.dao.ReadLaterDao
import com.pixiv.reader.core.database.dao.ReadingProgressDao
import com.pixiv.reader.core.database.dao.SearchHistoryDao
import com.pixiv.reader.core.database.dao.TargetTimestamp
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.feature.user.data.BackupCodec.toBackupItem
import com.pixiv.reader.feature.user.data.BackupCodec.toEntityOrNull
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.BufferedReader
import java.io.InputStreamReader
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// 为旧版 SQLite 的绑定参数上限留出其他条件的位置。
private const val IMPORT_KEY_BATCH = 500

data class BackupSummary(
    val historyCount: Int,
    val readLaterCount: Int,
    val searchHistoryCount: Int,
    val readingProgressCount: Int,
) {
    val totalRecords: Int get() = historyCount + readLaterCount + searchHistoryCount + readingProgressCount
}

private suspend fun <T> List<T>.mergeCards(
    timestamps: List<TargetTimestamp>,
    key: (T) -> Pair<String, Long>,
    stamp: (T) -> Long,
    delete: suspend (List<String>, List<Long>) -> Unit,
    insert: suspend (List<T>) -> Unit,
) {
    val local = timestamps.groupingBy { it.targetType.storedKey(it.targetId) }
        .fold(Long.MIN_VALUE) { latest, row -> maxOf(latest, row.timestamp) }
    val changed = newerRecords(local, key, stamp)
    val existing = changed.map(key).filter { it in local }.groupBy({ it.first }, { it.second })
    for ((type, ids) in existing) {
        for (keys in ids.chunked(IMPORT_KEY_BATCH)) delete(StoredCategory.aliases(type), keys)
    }
    if (changed.isNotEmpty()) insert(changed)
}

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

            val caller = currentCoroutineContext()
            caller.ensureActive()
            // 提交偏好后不再响应取消，避免在 DataStore 写入和 Room 提交之间仅回滚数据库。
            withContext(NonCancellable) {
                database.withTransaction {
                    if (historyEntities.isNotEmpty()) historyEntities.mergeCards(
                        browseHistoryDao.latestTimestamps(), { it.targetType.storedKey(it.targetId) }, { it.viewedAt },
                        browseHistoryDao::deleteByTargets, browseHistoryDao::upsertAll,
                    )
                    caller.ensureActive()
                    if (readLaterEntities.isNotEmpty()) readLaterEntities.mergeCards(
                        readLaterDao.latestTimestamps(), { it.targetType.storedKey(it.targetId) }, { it.addedAt },
                        readLaterDao::deleteByTargets, readLaterDao::upsertAll,
                    )
                    if (searchEntities.isNotEmpty()) {
                        val local = searchHistoryDao.latestTimestamps().associate { it.keyword to it.timestamp }
                        val changed = searchEntities.newerRecords(local, { it.keyword }, { it.searchedAt })
                        val existing = changed.asSequence().map { it.keyword }.filter { it in local }
                        for (keys in existing.chunked(IMPORT_KEY_BATCH)) searchHistoryDao.deleteByKeywords(keys)
                        if (changed.isNotEmpty()) searchHistoryDao.upsertAll(changed)
                    }
                    if (progressEntities.isNotEmpty()) readingProgressDao.mergeOnlineProgress(progressEntities)
                    caller.ensureActive()
                    doc.preferences?.let { userPreferences.importBackupSnapshot(it) }
                }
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
