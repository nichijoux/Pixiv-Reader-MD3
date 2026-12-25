package com.pixiv.reader.desktop.data

import com.google.gson.Gson
import com.google.gson.JsonParser
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.config.DetailImageQuality
import com.pixiv.reader.core.common.model.BackupCard
import com.pixiv.reader.core.common.model.BackupHistoryItem
import com.pixiv.reader.core.common.model.BackupReadLaterItem
import com.pixiv.reader.core.common.model.BackupReadingProgressItem
import com.pixiv.reader.core.common.model.BackupSearchHistoryItem
import com.pixiv.reader.core.common.model.LocalBackupDocument
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Preferences
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.ReadingPlace
import java.net.URI
import java.sql.Connection

internal data class SavedPosition(val place: ReadingPlace, val stamp: Long)
internal data class Transfer(
    val settings: Preferences?,
    val cards: List<Triple<Work, Boolean, Long>>,
    val searches: List<Pair<String, Long>>,
    val positions: List<SavedPosition>,
)

/** 只映射 Android v1 可携带字段，绝不直接导出偏好表、下载文件和本地阅读路径。 */
internal class DesktopBackup(private val gson: Gson) {
    private fun remoteImage(value: String?): String? {
        if (value.isNullOrBlank()) return null
        val uri = runCatching { URI(value) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        return value.takeIf {
            uri.scheme == "https" && uri.port in setOf(-1, 443) && uri.userInfo == null &&
                (host.endsWith(".pximg.net") || host.endsWith(".pixiv.net"))
        }
    }

    private val themes = listOf("system", "light", "dark")

    fun encode(db: Connection, settings: Preferences): String {
        val history = mutableListOf<BackupHistoryItem>()
        val later = mutableListOf<BackupReadLaterItem>()
        db.query("SELECT later, stamp, payload FROM cards ORDER BY stamp DESC") { row ->
            val work = gson.fromJson(row.getString(3), Work::class.java).restoredCard() ?: return@query
            val type = when {
                work.isNovel -> "novel"
                work.isImage -> "illust"
                work.kind == Kind.USER -> "user"
                else -> return@query
            }
            val cover = remoteImage(work.cover)
            val payload = gson.toJson(BackupCard(
                id = work.id, title = work.title, coverUrl = cover,
                width = work.width, height = work.height, pageCount = work.pageCount,
                authorId = work.creator.id, authorName = work.creator.name, authorAvatarUrl = remoteImage(work.creator.avatar),
                publishDate = work.date, seriesId = work.seriesId, seriesTitle = work.seriesTitle,
                bookmarks = work.favorites, favoriteCount = work.favorites, wordCount = work.wordCount, tags = work.tags,
                isR18 = work.adult, isAi = work.ai, serverMuted = work.muted, originalUrls = work.originals.mapNotNull(::remoteImage),
                kind = work.kind.name,
            ))
            val stamp = row.getLong(2)
            if (row.getInt(1) == 1) later.add(BackupReadLaterItem(type, work.id, work.title, cover, payload, stamp))
            else history.add(BackupHistoryItem(type, work.id, work.title, cover, payload, stamp))
        }
        val searches = db.query("SELECT term, stamp FROM searches") { BackupSearchHistoryItem(it.getString(1), it.getLong(2)) }
        val positions = db.query("SELECT * FROM positions WHERE source='' AND id>0") {
            BackupReadingProgressItem(novelId = it.getLong("id"), title = it.getString("title"),
                charOffset = it.getInt("offset"), updatedAt = it.getLong("stamp"), percentage = it.getInt("percentage"),
                coverUrl = remoteImage(it.getString("cover")), seriesId = it.getLong("series"), chapterOrder = it.getInt("chapter"))
        }
        val prefs = with(settings) {
            PreferencesBackupSnapshot(
                themeMode = themes.indexOf(theme), appLanguage = language, colorStyleEnabled = colorful,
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
            preferences = prefs, browseHistory = history, readLater = later, searchHistory = searches, readingProgress = positions))
    }

    fun decode(input: String, current: Preferences): Transfer {
        require(input.length in 1..(32 * 1024 * 1024))
        val tree = JsonParser.parseString(input).asJsonObject
        require(tree.get("schemaVersion")?.asInt == LocalBackupDocument.CURRENT_SCHEMA_VERSION)
        val doc = gson.fromJson(tree, LocalBackupDocument::class.java)
        val cards = buildList {
            doc.browseHistory.orEmpty().filterNotNull().forEach {
                card(it.targetType, it.targetId, it.title, it.coverUrl, it.payloadJson)?.let { work ->
                    add(Triple(work, false, it.viewedAt.coerceAtLeast(0)))
                }
            }
            doc.readLater.orEmpty().filterNotNull().forEach {
                card(it.targetType, it.targetId, it.title, it.coverUrl, it.payloadJson)?.let { work ->
                    add(Triple(work, true, it.addedAt.coerceAtLeast(0)))
                }
            }
        }
        return Transfer(
            doc.preferences?.let { current.merge(it) }, cards,
            doc.searchHistory.orEmpty().filterNotNull().mapNotNull {
                val term = it.keyword?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
                term to it.searchedAt.coerceAtLeast(0L)
            },
            doc.readingProgress.orEmpty().filterNotNull().filter { it.novelId > 0 }.map {
                SavedPosition(ReadingPlace(it.novelId, "", it.charOffset.coerceAtLeast(0), it.title.orEmpty(),
                    it.percentage.coerceIn(0, 100), remoteImage(it.coverUrl), it.seriesId.coerceAtLeast(0),
                    it.chapterOrder.coerceAtLeast(0)), it.updatedAt.coerceAtLeast(0))
            },
        )
    }

    private fun Preferences.merge(p: PreferencesBackupSnapshot): Preferences {
        // 与 Android 备份保持兼容。旧文件可只存 ID，新文件以首个竖线分隔显示名。
        val names = blockedNames.toMutableMap()
        blockedUsers.forEach { names.putIfAbsent(it, "") }
        for (raw in p.blockedUsers.orEmpty().filterNotNull()) {
            val id = raw.substringBefore('|').toLongOrNull()?.takeIf { it > 0 } ?: continue
            if (names[id].isNullOrBlank()) names[id] = raw.substringAfter('|', "").trim()
        }
        return mergeSettings(p).copy(
            blockedUsers = names.keys.toList(), blockedNames = names,
            blockedWorks = blockedWorks + p.blockedTargets.orEmpty().filterNotNull(),
            commentFilterRules = commentFilterRules + p.commentFilterRules.orEmpty().filterNotNull(),
        ).normalized()
    }

    private fun Preferences.mergeSettings(p: PreferencesBackupSnapshot) = copy(
        theme = p.themeMode?.let(themes::getOrNull) ?: theme, language = p.appLanguage ?: language,
        colorful = p.colorStyleEnabled ?: colorful, scale = p.appFontScale ?: scale,
        importedScale = p.appFontScale ?: importedScale,
        importedReaderSize = p.readerFontSize ?: importedReaderSize,
        importedLineSpacing = p.readerLineSpacing ?: importedLineSpacing,
        hideAdult = p.hideR18 ?: hideAdult, hideAi = p.hideAi ?: hideAi,
        bottomNavBarStyle = p.bottomNavBarStyle ?: bottomNavBarStyle,
        fontFollowsSystem = p.appFontFollowsSystem ?: fontFollowsSystem,
        portraitColumns = p.waterfallColumnsPortrait ?: portraitColumns,
        columns = p.waterfallColumnsLandscape ?: columns, mutedTags = mutedTags + p.mutedTags.orEmpty().filterNotNull(),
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
    )

    private fun card(type: String?, id: Long, title: String?, cover: String?, payload: String?): Work? {
        if (id <= 0L) return null
        val card = payload?.let { runCatching { parseCard(it, type?.trim() == "illust") }.getOrNull() } ?: BackupCard()
        val kind = when (type?.trim()) {
            "user" -> Kind.USER
            "novel" -> Kind.NOVEL
            "illust" -> when (card.kind) {
                "MANGA" -> Kind.MANGA
                "UGOIRA" -> Kind.UGOIRA
                else -> Kind.ILLUST
            }
            else -> return null
        }
        val image = remoteImage(cover) ?: remoteImage(card.coverUrl)
        val creator = if (kind == Kind.USER) Creator(id, title.orEmpty(), image)
            else Creator(card.authorId, card.authorName.orEmpty(), remoteImage(card.authorAvatarUrl))
        return Work(id, kind, title ?: card.title.orEmpty(), creator, image,
            card.width.coerceAtLeast(0), card.height.coerceAtLeast(0),
            tags = card.tags.orEmpty().filterNotNull(), date = card.publishDate.orEmpty(),
            originals = card.originalUrls.orEmpty().mapNotNull(::remoteImage), pageCount = card.pageCount.coerceAtLeast(1),
            wordCount = card.wordCount, favorites = card.favoriteCount ?: card.bookmarks,
            seriesId = card.seriesId, seriesTitle = card.seriesTitle, adult = card.isR18, ai = card.isAi, muted = card.serverMuted)
    }

    private fun parseCard(payload: String, illust: Boolean): BackupCard {
        val tree = JsonParser.parseString(payload).asJsonObject
        if (!illust || tree.has("kind") || !(tree.has("page_count") || tree.has("image_urls") || tree.has("illust_ai_type"))) {
            return gson.fromJson(tree, BackupCard::class.java)
        }
        val art = gson.fromJson(tree, Illust::class.java)
        return BackupCard(
            id = art.id, title = art.title, kind = art.type?.uppercase(), coverUrl = art.image_urls?.medium ?: art.image_urls?.best(),
            width = art.width, height = art.height, pageCount = art.page_count, bookmarks = art.total_bookmarks ?: 0,
            authorId = art.user?.id ?: 0, authorName = art.user?.name, authorAvatarUrl = art.user?.profile_image_urls?.best(),
            publishDate = art.create_date, seriesId = art.series?.id, seriesTitle = art.series?.title,
            tags = art.tags.orEmpty().filterNotNull().mapNotNull { it.displayName },
            originalUrls = art.meta_pages.orEmpty().filterNotNull().mapNotNull { it.image_urls?.original }
                .ifEmpty { listOfNotNull(art.meta_single_page?.original_image_url ?: art.image_urls?.original) },
            isR18 = art.isR18(), isAi = art.isAi(), serverMuted = art.is_muted == true || art.visible == false,
        )
    }
}
