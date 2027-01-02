package com.pixiv.reader.desktop.data

import com.pixiv.reader.core.common.model.storedFields
import com.google.gson.Gson
import com.pixiv.reader.core.common.model.BackupImport
import com.pixiv.reader.core.common.model.decodeBackup
import com.pixiv.reader.core.common.model.portablePreferences
import com.pixiv.reader.core.common.model.BackupHistoryItem
import com.pixiv.reader.core.common.model.BackupReadLaterItem
import com.pixiv.reader.core.common.model.BackupReadingProgressItem
import com.pixiv.reader.core.common.model.BackupSearchHistoryItem
import com.pixiv.reader.core.common.model.LocalBackupDocument
import com.pixiv.reader.core.common.model.StoredCategory
import com.pixiv.reader.core.common.model.mergeBackup
import com.pixiv.reader.core.common.model.portableCard
import com.pixiv.reader.core.common.model.portableImage
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.ReadingPlace
import com.pixiv.reader.feature.discover.state.SavedSearch
import java.sql.Connection

internal data class SavedPosition(val place: ReadingPlace, val stamp: Long)
/** 只映射 Android v1 可携带字段，绝不直接导出偏好表、下载文件和本地阅读路径。 */
internal class DesktopBackup(private val gson: Gson) {

    fun encode(db: Connection, settings: Preferences, saved: List<SavedSearch>): String {
        val history = mutableListOf<BackupHistoryItem>()
        val later = mutableListOf<BackupReadLaterItem>()
        db.query("SELECT later, stamp, payload FROM cards ORDER BY stamp DESC") { row ->
            val work = runCatching { gson.fromJson(row.getString(3), Work::class.java) }.getOrNull()
                .restoredCard(keepPageSlots = true) ?: return@query
            val type = StoredCategory.find(work.kind.name.lowercase())?.type ?: return@query
            val cover = portableImage(work.cover)
            val payload = gson.toJson(work.storedFields().portableCard())
            val stamp = row.getLong(2)
            if (row.getInt(1) == 1) later.add(BackupReadLaterItem(type, work.id, work.title, cover, payload, stamp))
            else history.add(BackupHistoryItem(type, work.id, work.title, cover, payload, stamp))
        }
        val searches = db.query("SELECT term, stamp FROM searches") { BackupSearchHistoryItem(it.getString(1), it.getLong(2)) }
        val positions = db.query("SELECT * FROM positions WHERE source='' AND id>0") {
            BackupReadingProgressItem(novelId = it.getLong("id"), title = it.getString("title"),
                charOffset = it.getInt("offset"), updatedAt = it.getLong("stamp"), percentage = it.getInt("percentage"),
                coverUrl = portableImage(it.getString("cover")), seriesId = it.getLong("series"), chapterOrder = it.getInt("chapter"))
        }
        val prefs = with(settings) {
            settingsFields().copy(
                savedSearchesJson = saved.takeIf { it.isNotEmpty() }?.let { gson.toJson(it) },
                appFontScale = importedScale ?: scale,
                filterSpamComments = spamFilter, mutedTags = mutedTags,
                commentFilterRules = commentFilterRules, blockedTargets = blockedWorks.toList(),
                blockedUsers = blockedUsers.map { "$it|${blockedNames[it].orEmpty()}" },
                readerFontSize = importedReaderSize ?: readerSize.toFloat(),
                readerLineSpacing = importedLineSpacing ?: lineSpacing,
            )
        }
        // 所有卡片都从 Work 投影为受限的 v1 字段，无需逐行再反序列化刚生成的 payloadJson。
        return gson.toJson(LocalBackupDocument(appVersion = "desktop", exportedAt = System.currentTimeMillis(),
            preferences = prefs.portablePreferences(), browseHistory = history, readLater = later,
            searchHistory = searches, readingProgress = positions))
    }

    fun decode(input: String): BackupImport {
        require(input.length in 1..(32 * 1024 * 1024))
        return BackupImport(gson.decodeBackup(input, requireVersion = true))
    }

    // 桌面只能在本机授权壁纸和剪贴板。旧版导入的显示值由 normalized 限幅并保留可往返原值。
    fun Preferences.merge(p: PreferencesBackupSnapshot): Preferences = applyFields(p.copy(
        autoWallpaperSource = p.autoWallpaperSource?.takeIf { !autoWallpaper && it in 0..2 },
        autoWallpaperInterval = p.autoWallpaperInterval?.takeIf { !autoWallpaper && it in 0..2 },
    )).copy(
        importedScale = p.appFontScale ?: importedScale,
        importedReaderSize = p.readerFontSize ?: importedReaderSize,
        importedLineSpacing = p.readerLineSpacing ?: importedLineSpacing,
    ).editFilters { it.mergeBackup(p) }.normalized()

}
