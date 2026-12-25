package com.pixiv.reader.desktop.data

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.pixiv.api.model.Illust
import com.pixiv.api.model.MetaPage
import com.pixiv.reader.core.common.config.DetailImageQuality
import com.pixiv.reader.core.common.config.ThemeMode
import com.pixiv.reader.core.common.model.BackupCard
import com.pixiv.reader.core.common.model.BackupHistoryItem
import com.pixiv.reader.core.common.model.BackupReadLaterItem
import com.pixiv.reader.core.common.model.BackupReadingProgressItem
import com.pixiv.reader.core.common.model.BackupSearchHistoryItem
import com.pixiv.reader.core.common.model.LocalBackupDocument
import com.pixiv.reader.core.common.model.StoredCategory
import com.pixiv.reader.core.common.model.checkedV1
import com.pixiv.reader.core.common.model.mergeBackup
import com.pixiv.reader.core.common.model.portableCard
import com.pixiv.reader.core.common.model.portableImage
import com.pixiv.reader.core.common.model.portablePreferences
import com.pixiv.reader.core.common.model.validHistory
import com.pixiv.reader.core.common.model.validLater
import com.pixiv.reader.core.common.model.validProgress
import com.pixiv.reader.core.common.model.validSearch
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.ReadingPlace
import com.pixiv.reader.feature.discover.state.SavedSearch
import java.sql.Connection

internal data class SavedPosition(val place: ReadingPlace, val stamp: Long)
internal data class Transfer(
    val settings: Preferences?,
    val cards: List<Triple<Work, Boolean, Long>>,
    val searches: List<Pair<String, Long>>,
    val positions: List<SavedPosition>,
    val savedSearches: String?,
)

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
            PreferencesBackupSnapshot(
                themeMode = themeMode.value, appLanguage = language, colorStyleEnabled = colorful,
                savedSearchesJson = saved.takeIf { it.isNotEmpty() }?.let { gson.toJson(it) },
                appFontScale = importedScale ?: scale, appFontFollowsSystem = useSystemFontScale,
                bottomNavBarStyle = bottomNavBarStyle, hideR18 = hideAdult, hideAi = hideAi,
                waterfallColumnsPortrait = effectivePortraitColumns, waterfallColumnsLandscape = columns,
                illustCompactCard = compact, defaultBookmarkPrivate = privateFavorites,
                detailImageQuality = detailQuality.value, thumbImageQuality = thumbQuality,
                doubleTapBookmark = doubleTapBookmark, viewerOrientation = viewerOrientation, viewerTapPaging = viewerTapPaging,
                novelDefaultTab = novelDefaultTab, novelDefaultLanguage = novelDefaultLanguage,
                followSortMode = followSortMode, filterSpamComments = spamFilter,
                commentFilterRules = commentFilterRules, blockedTargets = blockedWorks.toList(),
                blockedUsers = blockedUsers.map { "$it|${blockedNames[it].orEmpty()}" },
                autoWallpaperSource = wallpaperSource, autoWallpaperInterval = wallpaperInterval,
                imageCacheLimit = imageCacheLimit, novelFileNameTemplate = novelFileTemplate,
                novelFileNameTemplateSeries = seriesFileTemplate,
                mutedTags = mutedTags, illustFolderByAuthor = authorFolders, illustFileNameTemplate = fileTemplate,
                readerTheme = readerTheme, readerFontSize = importedReaderSize ?: readerSize.toFloat(), readerFontFamily = fontFamily,
                readerPageMode = readerMode, readerDualPageMode = effectiveDualMode,
                readerFontWeight = readerWeight, readerParagraphIndent = readerIndent, readerParagraphSpacing = paragraphSpacing,
                readerLetterSpacing = letterSpacing, readerLineSpacing = importedLineSpacing ?: lineSpacing, readerChineseConvert = convert,
            )
        }
        return gson.toJson(LocalBackupDocument(appVersion = "desktop", exportedAt = System.currentTimeMillis(),
            preferences = prefs.portablePreferences(), browseHistory = history, readLater = later, searchHistory = searches, readingProgress = positions))
    }

    fun decode(input: String, current: Preferences): Transfer {
        require(input.length in 1..(32 * 1024 * 1024))
        val tree = JsonParser.parseString(input).asJsonObject
        require(tree.get("schemaVersion")?.asInt == LocalBackupDocument.CURRENT_SCHEMA_VERSION)
        val doc = gson.fromJson(tree, LocalBackupDocument::class.java).checkedV1()
        val cards = buildList {
            doc.browseHistory.orEmpty().mapNotNull { it.validHistory() }.forEach {
                card(it.targetType, it.targetId, it.title, it.coverUrl, it.payloadJson)?.let { work ->
                    add(Triple(work, false, it.viewedAt))
                }
            }
            doc.readLater.orEmpty().mapNotNull { it.validLater() }.forEach {
                card(it.targetType, it.targetId, it.title, it.coverUrl, it.payloadJson)?.let { work ->
                    add(Triple(work, true, it.addedAt))
                }
            }
        }
        return Transfer(
            doc.preferences?.let { current.merge(it) }, cards,
            doc.searchHistory.orEmpty().mapNotNull { it.validSearch() }.map { requireNotNull(it.keyword) to it.searchedAt },
            doc.readingProgress.orEmpty().mapNotNull { it.validProgress() }.map {
                SavedPosition(ReadingPlace(it.novelId, "", it.charOffset, it.title.orEmpty(),
                    it.percentage, portableImage(it.coverUrl), it.seriesId, it.chapterOrder), it.updatedAt)
            },
            doc.preferences?.savedSearchesJson,
        )
    }

    private fun Preferences.merge(p: PreferencesBackupSnapshot): Preferences = copy(
        theme = ThemeMode.entries.firstOrNull { it.value == p.themeMode }?.preferenceName ?: theme,
        language = p.appLanguage ?: language,
        colorful = p.colorStyleEnabled ?: colorful, scale = p.appFontScale ?: scale,
        importedScale = p.appFontScale ?: importedScale,
        importedReaderSize = p.readerFontSize ?: importedReaderSize,
        importedLineSpacing = p.readerLineSpacing ?: importedLineSpacing,
        hideAdult = p.hideR18 ?: hideAdult, hideAi = p.hideAi ?: hideAi,
        bottomNavBarStyle = p.bottomNavBarStyle ?: bottomNavBarStyle,
        fontFollowsSystem = p.appFontFollowsSystem ?: fontFollowsSystem,
        portraitColumns = p.waterfallColumnsPortrait ?: portraitColumns,
        columns = p.waterfallColumnsLandscape ?: columns,
        compact = p.illustCompactCard ?: compact, privateFavorites = p.defaultBookmarkPrivate ?: privateFavorites,
        originalQuality = p.detailImageQuality?.let { it == DetailImageQuality.ORIGINAL.value } ?: originalQuality,
        originalWifiOnly = p.detailImageQuality?.let { it == DetailImageQuality.ORIGINAL_WIFI.value } ?: originalWifiOnly,
        thumbQuality = p.thumbImageQuality ?: thumbQuality,
        doubleTapBookmark = p.doubleTapBookmark ?: doubleTapBookmark,
        viewerOrientation = p.viewerOrientation ?: viewerOrientation,
        viewerTapPaging = p.viewerTapPaging ?: viewerTapPaging,
        novelDefaultTab = p.novelDefaultTab ?: novelDefaultTab,
        novelDefaultLanguage = p.novelDefaultLanguage ?: novelDefaultLanguage,
        followSortMode = p.followSortMode ?: followSortMode,
        // 壁纸和剪贴板必须由用户在本机主动开启。恢复备份仅合并图源和间隔。
        wallpaperSource = p.autoWallpaperSource?.takeIf { !autoWallpaper && it in 0..2 } ?: wallpaperSource,
        wallpaperInterval = p.autoWallpaperInterval?.takeIf { !autoWallpaper && it in 0..2 } ?: wallpaperInterval,
        imageCacheLimit = p.imageCacheLimit ?: imageCacheLimit,
        novelFileTemplate = p.novelFileNameTemplate ?: novelFileTemplate,
        seriesFileTemplate = p.novelFileNameTemplateSeries ?: seriesFileTemplate,
        authorFolders = p.illustFolderByAuthor ?: authorFolders, fileTemplate = p.illustFileNameTemplate ?: fileTemplate,
        spamFilter = p.filterSpamComments ?: spamFilter, readerSize = p.readerFontSize?.toInt() ?: readerSize,
        readerTheme = p.readerTheme ?: readerTheme, readerMode = p.readerPageMode ?: readerMode,
        dualPage = p.readerDualPageMode?.let { it != 0 } ?: dualPage, readerDualMode = p.readerDualPageMode ?: readerDualMode,
        lineSpacing = p.readerLineSpacing ?: lineSpacing, readerWeight = p.readerFontWeight ?: readerWeight,
        readerIndent = p.readerParagraphIndent ?: readerIndent, paragraphSpacing = p.readerParagraphSpacing ?: paragraphSpacing,
        letterSpacing = p.readerLetterSpacing ?: letterSpacing, convert = p.readerChineseConvert ?: convert,
        fontFamily = p.readerFontFamily ?: fontFamily,
    ).editFilters { it.mergeBackup(p) }.normalized()

    private fun card(type: String?, id: Long, title: String?, cover: String?, payload: String?): Work? {
        val category = type?.let(StoredCategory::find) ?: return null
        val card = payload?.let { runCatching { parseCard(it, category == StoredCategory.ILLUST).portableCard() }.getOrNull() }
            ?: BackupCard()
        val kind = when (category) {
            StoredCategory.USER -> Kind.USER
            StoredCategory.NOVEL -> Kind.NOVEL
            StoredCategory.ILLUST -> when (card.kind ?: type.uppercase()) {
                "MANGA" -> Kind.MANGA
                "UGOIRA" -> Kind.UGOIRA
                else -> Kind.ILLUST
            }
        }
        val image = portableImage(cover) ?: card.coverUrl
        val creator = if (kind == Kind.USER) Creator(id, title.orEmpty(), image)
            else Creator(card.authorId, card.authorName.orEmpty(), card.authorAvatarUrl)
        return Work(id, kind, title ?: card.title.orEmpty(), creator, image,
            card.width, card.height,
            tags = card.tags.orEmpty(), date = card.publishDate.orEmpty(),
            originals = card.originalUrls.orEmpty(), pageCount = card.pageCount,
            wordCount = card.wordCount, favorites = card.favoriteCount ?: card.bookmarks,
            seriesId = card.seriesId, seriesTitle = card.seriesTitle, adult = card.isR18, ai = card.isAi, muted = card.serverMuted)
    }

    private fun parseCard(payload: String, illust: Boolean): BackupCard {
        val tree = JsonParser.parseString(payload).asJsonObject
        if (!illust || tree.has("kind") || !(tree.has("page_count") || tree.has("image_urls") || tree.has("illust_ai_type"))) {
            return gson.fromJson(tree, BackupCard::class.java)
        }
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
