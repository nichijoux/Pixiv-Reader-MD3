package com.pixiv.reader.desktop.data

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.pixiv.reader.core.common.model.StoredPayload
import com.pixiv.reader.core.common.model.BackupImport
import com.pixiv.reader.core.common.model.card
import com.pixiv.reader.core.common.model.decodeBackup
import com.pixiv.reader.core.common.model.encodeBackup
import com.pixiv.api.model.Illust
import com.pixiv.api.model.MetaPage
import com.pixiv.reader.core.common.model.BackupCard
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
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Kind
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
            val payload = gson.toJson(BackupCard(
                id = work.id, title = work.title, coverUrl = cover,
                width = work.width, height = work.height, pageCount = work.pageCount,
                authorId = work.creator.id, authorName = work.creator.name, authorAvatarUrl = work.creator.avatar,
                publishDate = work.date, seriesId = work.seriesId, seriesTitle = work.seriesTitle,
                bookmarks = work.favorites, favoriteCount = work.favorites, wordCount = work.wordCount, tags = work.tags,
                isR18 = work.adult, isAi = work.ai, serverMuted = work.muted, originalUrls = work.originals,
                kind = work.kind.name,
            ).portableCard())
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
        return gson.encodeBackup(LocalBackupDocument(appVersion = "desktop", exportedAt = System.currentTimeMillis(),
            preferences = prefs, browseHistory = history, readLater = later, searchHistory = searches, readingProgress = positions))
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
        spamFilter = p.filterSpamComments ?: spamFilter,
    ).editFilters { it.mergeBackup(p) }.normalized()

    fun card(type: String?, row: StoredPayload): Work? {
        val category = type?.let(StoredCategory::find) ?: return null
        val card = row.card(gson, if (category == StoredCategory.ILLUST) ::parseIllust else null) ?: BackupCard()
        val kind = when (category) {
            StoredCategory.USER -> Kind.USER
            StoredCategory.NOVEL -> Kind.NOVEL
            StoredCategory.ILLUST -> when (card.kind ?: type.uppercase()) {
                "MANGA" -> Kind.MANGA
                "UGOIRA" -> Kind.UGOIRA
                else -> Kind.ILLUST
            }
        }
        val image = row.cover ?: card.coverUrl
        val creator = if (kind == Kind.USER) Creator(row.id, row.title.orEmpty(), image)
            else Creator(card.authorId, card.authorName.orEmpty(), card.authorAvatarUrl)
        return Work(row.id, kind, row.title ?: card.title.orEmpty(), creator, image,
            card.width, card.height,
            tags = card.tags.orEmpty(), date = card.publishDate.orEmpty(),
            originals = card.originalUrls.orEmpty(), pageCount = card.pageCount,
            wordCount = card.wordCount, favorites = card.favoriteCount ?: card.bookmarks,
            seriesId = card.seriesId, seriesTitle = card.seriesTitle, adult = card.isR18, ai = card.isAi, muted = card.serverMuted)
    }

    private fun parseIllust(tree: JsonObject): BackupCard {
        val art = gson.fromJson(tree, Illust::class.java)
        val pages: List<MetaPage?> = art.meta_pages.orEmpty()
        return BackupCard(
            id = art.id, title = art.title, kind = art.type?.uppercase(), coverUrl = art.image_urls?.medium ?: art.image_urls?.best(),
            width = art.width, height = art.height, pageCount = art.page_count, bookmarks = art.total_bookmarks ?: 0,
            authorId = art.user?.id ?: 0, authorName = art.user?.name, authorAvatarUrl = art.user?.profile_image_urls?.best(),
            publishDate = art.create_date, seriesId = art.series?.id, seriesTitle = art.series?.title,
            tags = art.tags.orEmpty().filterNotNull().mapNotNull { it.displayName },
            originalUrls = pages.map { it?.image_urls?.original.orEmpty() }
                .ifEmpty { listOfNotNull(art.meta_single_page?.original_image_url ?: art.image_urls?.original) },
            isR18 = art.isR18(), isAi = art.isAi(), serverMuted = art.is_muted == true || art.visible == false,
        )
    }
}
