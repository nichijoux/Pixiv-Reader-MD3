package com.pixiv.reader.desktop.data

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.pixiv.reader.core.common.config.AppFontScale
import com.pixiv.reader.core.common.config.AppLanguage
import com.pixiv.reader.core.common.config.BottomNavBarStyle
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.IllustDisplayConfig
import com.pixiv.reader.core.common.config.NovelDefaultTab
import com.pixiv.reader.core.common.config.NovelLanguageFilter
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.config.ViewerOrientation
import com.pixiv.reader.core.common.config.ImageCacheLimit
import com.pixiv.reader.core.common.config.ReaderTypography
import com.pixiv.reader.core.common.config.snapshotName
import com.pixiv.reader.core.common.config.snapshotRows
import com.pixiv.reader.core.common.model.limitedWindow
import com.pixiv.reader.core.common.format.NovelFileNameTemplate
import com.pixiv.reader.core.common.model.READING_BATCH
import com.pixiv.reader.core.common.model.ReadingCandidate
import com.pixiv.reader.core.common.model.ReadingSource
import com.pixiv.reader.core.common.model.StorageReview
import com.pixiv.reader.core.common.model.StorageUsage
import com.pixiv.reader.core.common.model.StoredCategory
import com.pixiv.reader.core.common.model.mergeSavedSearches
import com.pixiv.reader.core.common.model.missingRecords
import com.pixiv.reader.core.common.model.newerRecords
import com.pixiv.reader.core.common.model.searchTerm
import com.pixiv.reader.core.common.model.latestReading
import com.pixiv.reader.core.common.model.recentReadings
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot
import com.pixiv.reader.feature.discover.state.SavedSearch
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.decodeSearchHistory
import com.pixiv.reader.feature.discover.state.durationRange
import com.pixiv.reader.feature.discover.state.savedSearch
import com.pixiv.reader.feature.discover.state.withSavedSearch
import com.pixiv.reader.shared.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.IOException
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

private val Work.category get() = StoredCategory.find(kind.name.lowercase())
private val Work.recordKind get() = category?.type?.uppercase() ?: kind.name

// IN 子句只由固定枚举生成，不能把检索条件或数据库内容拼进 SQL。
private val kindGroups = StoredCategory.entries.associateWith { category ->
    category.types.joinToString(",", "(", ")") { "'${it.uppercase()}'" }
}
private val imageKinds = kindGroups.getValue(StoredCategory.ILLUST)

private fun List<String?>?.restoredSlots() = orEmpty().map { it.orEmpty() }

// Gson 读取老快照时可能跳过非空字段的默认值，只修复读取到的展示副本。
internal fun Work?.restoredCard(keepPageSlots: Boolean = false): Work? {
    if (this == null || id <= 0L) return null
    val storedKind: Kind? = kind
    val owner: Creator? = creator
    return copy(
        kind = storedKind ?: return null,
        title = title.orEmpty(),
        creator = owner?.copy(name = owner.name.orEmpty(), about = owner.about.orEmpty()) ?: Creator(0, ""),
        caption = caption.orEmpty(),
        tags = tags.orEmpty().filterNotNull(),
        cardTags = cardTags?.filterNotNull(),
        date = date.orEmpty(),
        pages = if (keepPageSlots) pages.restoredSlots() else pages.orEmpty().filterNotNull(),
        originals = if (keepPageSlots) originals.restoredSlots() else originals.orEmpty().filterNotNull(),
        pageCount = pageCount.coerceAtLeast(1),
        previews = previews?.mapNotNull { it.restoredCard() },
    )
}

private val pageType = object : TypeToken<Page<Work>>() {}.type

private typealias PositionSnapshot = Map<Pair<Long, String>, SavedPosition>

private class PositionKeys(val id: Long, val alias: Long = id, val since: Long = Long.MIN_VALUE)

private fun String.isDocument() = ReadingSource.from(this) == ReadingSource.LOCAL

private fun documentModified(source: String): Long? = try {
    val path = Path.of(source)
    if (!path.isAbsolute) null else Files.readAttributes(path, BasicFileAttributes::class.java)
        .takeIf { it.isRegularFile }?.lastModifiedTime()?.toMillis()
} catch (_: InvalidPathException) {
    null
} catch (_: IOException) {
    null
} catch (_: SecurityException) {
    null
}

private fun Float.desktopScale() = AppFontScale.display(this, minimum = .75f)
private fun Float.desktopLineSpacing() = ReaderTypography.lineSpacing(this)
private fun Int.desktopReaderSize() = coerceIn(ReaderTypography.sizes)

// 本机无法精确显示的导入值，在对应控件被改动前仍原样导出。
private inline fun Float?.keepOriginal(
    range: ClosedFloatingPointRange<Float>,
    displayed: Float,
    display: (Float) -> Float,
) = this?.takeIf { it in range && it != displayed && display(it) == displayed }

internal fun Preferences.normalized() = copy(
    seenTours = seenTours.orEmpty(),
    language = AppLanguage.from(language),
    theme = themeMode.preferenceName,
    columns = IllustDisplayConfig.columnsOrAuto(columns),
    portraitColumns = portraitColumns?.let { IllustDisplayConfig.columnsOrAuto(it) },
    bottomNavBarStyle = BottomNavBarStyle.from(bottomNavBarStyle).value,
    thumbQuality = ThumbImageQuality.from(thumbQuality).value,
    originalWifiOnly = !originalQuality && originalWifiOnly,
    viewerOrientation = ViewerOrientation.from(viewerOrientation).value,
    novelDefaultTab = NovelDefaultTab.from(novelDefaultTab).value,
    novelDefaultLanguage = NovelLanguageFilter.from(novelDefaultLanguage).value,
    followSortMode = FollowSortMode.from(followSortMode).value,
    imageCacheLimit = ImageCacheLimit.from(imageCacheLimit).value,
    fileTemplate = fileTemplate.orEmpty(),
    novelFileTemplate = novelFileTemplate.orEmpty().ifBlank { NovelFileNameTemplate.DEFAULT_SINGLE },
    seriesFileTemplate = seriesFileTemplate.orEmpty().ifBlank { NovelFileNameTemplate.DEFAULT_SERIES },
    readerSize = readerSize.desktopReaderSize(),
    readerTheme = readerTheme.coerceIn(0, 3),
    readerMode = readerMode.coerceIn(0, 2),
    readerDualMode = readerDualMode?.takeIf { it in 0..3 },
    readerWeight = readerWeight.coerceIn(100, 900),
    readerIndent = readerIndent.coerceIn(0, 4),
    paragraphSpacing = ReaderTypography.paragraphSpacing(paragraphSpacing),
    readerBrightness = ReaderTypography.brightness(readerBrightness),
    readerManualBrightness = ReaderTypography.manualBrightness(readerManualBrightness),
    lineSpacing = lineSpacing.desktopLineSpacing(),
    letterSpacing = ReaderTypography.letterSpacing(letterSpacing),
    convert = convert.coerceIn(0, 2),
    scale = scale.desktopScale(),
    importedScale = importedScale.keepOriginal(PreferencesBackupSnapshot.APP_FONT_SCALE, scale.desktopScale(), Float::desktopScale),
    importedReaderSize = importedReaderSize.keepOriginal(PreferencesBackupSnapshot.READER_FONT_SIZE, readerSize.desktopReaderSize().toFloat()) {
        it.toInt().desktopReaderSize().toFloat()
    },
    importedLineSpacing = importedLineSpacing.keepOriginal(
        PreferencesBackupSnapshot.READER_LINE_SPACING, lineSpacing.desktopLineSpacing(), Float::desktopLineSpacing,
    ),
    fontFamily = ReaderTypography.family(fontFamily, customAvailable = true),
    mirror = mirror.orEmpty().trim().lowercase(), proxyHost = proxyHost.orEmpty().trim(),
    outputFolder = outputFolder.orEmpty(),
    mutedTags = mutedTags.orEmpty().filterNotNull().map(String::trim).filter(String::isNotBlank).distinct(),
    commentFilterRules = commentFilterRules.orEmpty().filterNotNull().map(String::trim).filter(String::isNotBlank).distinct(),
    blockedNames = buildMap {
        val names: Map<out Long?, String?>? = blockedNames
        for ((id, name) in names.orEmpty()) {
            if (id != null && id > 0 && id in blockedUsers.orEmpty()) put(id, name.orEmpty())
        }
    },
    blockedUsers = blockedUsers.orEmpty().filterNotNull().filter { it > 0 }.distinct(),
    blockedWorks = blockedWorks.orEmpty().filterNotNull().filterTo(mutableSetOf()) { value ->
        value.substringBefore(':') in setOf("illust", "novel") && (value.substringAfter(':').toLongOrNull() ?: 0) > 0
    },
)

/** 每个账号独立文件。单连接串行提交，切换账号后旧库即使还有回调也无法写入新库。 */
class DesktopLibrary internal constructor(
    root: Path,
    val owner: Long,
    private val fileModified: (String) -> Long?,
) : Library, QueueStore, AutoCloseable {
    constructor(root: Path, owner: Long) : this(root, owner, ::documentModified)

    private val gson = Gson()
    private val lock = Any()
    private val cleanup = StorageReview<PreviewScan>()
    private val pending = mutableMapOf<Pair<Long, String>, SavedPosition>()
    private var downloadedBooks: Map<String, Long>? = null
    private var closing = false
    private val directory: Path
    val previews: DesktopPreviews
    private val db: Connection
    private val prefs: MutableStateFlow<Preferences>
    private val setup = MutableStateFlow(false)
    override val appearanceReady = setup.asStateFlow()
    private val revision = MutableStateFlow(0L)
    override val preferences get() = prefs.asStateFlow()
    override val changed = revision.asStateFlow()

    init {
        require(owner >= 0)
        directory = Files.createDirectories(root.resolve("accounts").resolve(owner.toString()))
        previews = DesktopPreviews(directory.resolve("previews.db"))
        db = DriverManager.getConnection("jdbc:sqlite:${directory.resolve("library.db").toAbsolutePath()}")
        try {
            db.initialize()
            val raw = db.value("preferences")
            val account = raw?.let {
                runCatching { gson.fromJson(it, Preferences::class.java).normalized() }.getOrNull()
            }
            // 设备级只保留登录前网络设置和首次向导的初始主题、语言，不复制账号偏好。
            db.update("ATTACH DATABASE ? AS device", root.resolve("device.db").toAbsolutePath().toString())
            db.update("""CREATE TABLE IF NOT EXISTS device.network (
                id INTEGER PRIMARY KEY, mirror TEXT NOT NULL, host TEXT NOT NULL, port INTEGER NOT NULL, socks INTEGER NOT NULL)""")
            db.update("""CREATE TABLE IF NOT EXISTS device.appearance (
                id INTEGER PRIMARY KEY, theme TEXT NOT NULL, language TEXT NOT NULL)""")
            val initial = db.query("SELECT theme, language FROM device.appearance WHERE id=1") {
                Preferences(theme = it.getString(1), language = it.getString(2)).normalized()
            }.singleOrNull()
            setup.value = initial != null
            val local = account ?: initial ?: Preferences()
            val network = db.query("SELECT mirror, host, port, socks FROM device.network WHERE id=1") {
                local.copy(mirror = it.getString(1), proxyHost = it.getString(2), proxyPort = it.getInt(3), socks = it.getBoolean(4))
            }
            prefs = MutableStateFlow(network.singleOrNull() ?: local)
            previews.resize(ImageCacheLimit.from(prefs.value.imageCacheLimit).bytes)
        } catch (e: Throwable) {
            db.close()
            throw e
        }
    }

    private suspend fun <T> access(flush: Boolean = false, block: Connection.() -> T): T = withContext(Dispatchers.IO) {
        val snapshot = if (flush) synchronized(pending) { pending.toMap() } else emptyMap()
        val modified = if (snapshot.isEmpty()) emptyMap() else pendingDocuments(snapshot).associateWith { modifiedTime(it) }
        synchronized(lock) {
            check(!db.isClosed)
            if (snapshot.isNotEmpty()) db.drainPositions(snapshot, modified)
            db.block()
        }
    }

    private fun Connection.value(name: String) =
        query("SELECT payload FROM config WHERE name=?", name) { it.getString(1) }.firstOrNull()

    private fun Connection.set(name: String, payload: String) {
        update("INSERT OR REPLACE INTO config VALUES(?,?)", name, payload)
    }

    override suspend fun finishAppearance(theme: String?, language: String?) = access {
        if (setup.value) return@access
        val old = prefs.value
        val next = old.copy(theme = theme ?: old.theme, language = language ?: old.language).normalized()
        val initial = if (theme != null && language != null) next else Preferences()
        transaction {
            update("INSERT OR IGNORE INTO device.appearance VALUES(1,?,?)", initial.theme, initial.language)
            if (next != old) set("preferences", gson.toJson(next))
        }
        setup.value = true
        prefs.value = next
    }

    override suspend fun save(settings: Preferences) = access {
        val next = settings.normalized()
        val old = prefs.value
        transaction {
            set("preferences", gson.toJson(next))
            if (old.mirror != next.mirror || old.proxyHost != next.proxyHost || old.proxyPort != next.proxyPort ||
                old.socks != next.socks) {
                update("INSERT OR REPLACE INTO device.network VALUES(1,?,?,?,?)",
                    next.mirror, next.proxyHost, next.proxyPort, next.socks)
            }
        }
        if (old.imageCacheLimit != next.imageCacheLimit) previews.resize(ImageCacheLimit.from(next.imageCacheLimit).bytes)
        prefs.value = next
    }

    private fun localSize(path: Path) = runCatching {
        val attributes = Files.readAttributes(path, BasicFileAttributes::class.java, LinkOption.NOFOLLOW_LINKS)
        if (attributes.isRegularFile) attributes.size() else 0L
    }.getOrDefault(0L)

    override suspend fun previewBytes(): Long = access { previews.usage().first }

    override suspend fun storageUsage(): StorageUsage = withContext(Dispatchers.IO) {
        // 只统计本账号的已登记文件，不扫描用户选定的目录，也不跟随文件链接。
        val files = queue().flatMap { it.files.orEmpty() }.mapNotNull {
            runCatching { Path.of(it).takeIf(Path::isAbsolute)?.normalize() }.getOrNull()
        }.distinct()
        val downloaded = files.sumOf {
            currentCoroutineContext().ensureActive()
            localSize(it)
        }
        val databases = listOf("library.db", "library.db-wal", "library.db-shm").sumOf { localSize(directory.resolve(it)) }
        val fonts = localSize(directory.resolve("reader-font.bin"))
        access {
            val previews = previews.inspect()
            val usage = StorageUsage.measured(
                downloads = downloaded, databases = databases, fonts = fonts,
                cacheBytes = previews.bytes, expiredCache = previews.expired,
            )
            cleanup.record(usage, previews)
        }
    }

    override suspend fun clearCache() = previews.requests.clear {
        previews.clear(onlyExpired = false)
        access {
            cleanup.invalidate()
            update("DELETE FROM config WHERE name LIKE 'snapshot:%'")
        }
    }

    override suspend fun cleanUnused(confirmed: StorageUsage?): Long {
        val usage = confirmed ?: storageUsage()
        val snapshot = access { cleanup.take(usage) } ?: return 0L
        return previews.clear(onlyExpired = true, confirmed = snapshot)
    }

    override suspend fun restore(query: Query, rules: FeedFilter): Page<Work>? = access {
        val name = rules.snapshotName("snapshot:${gson.toJson(query)}")
        val raw = value(name) ?: return@access null
        val page = runCatching { gson.fromJson<Page<Work>>(raw, pageType) }.getOrNull() ?: return@access null
        page.copy(items = page.items.orEmpty().mapNotNull { it.restoredCard() }, series = page.series.restoredCard())
    }

    override suspend fun snapshot(query: Query, content: Page<Work>, rules: FeedFilter) {
        val caller = currentCoroutineContext()
        access {
            // 等待库锁期间可能已换过滤条件，必须在删除旧行前重新检查。
            caller.ensureActive()
            val name = "snapshot:${gson.toJson(query)}"
            val items = rules.snapshotRows(content.items, Work::blockKey) { rules.accepts(query, it) }
            transaction {
                update("DELETE FROM config WHERE name=? OR instr(name,?)=1", name, "$name:")
                if (items.isNotEmpty()) set(rules.snapshotName(name), gson.toJson(content.copy(items = items)))
            }
        }
    }

    private fun Query.storedTypeClause(): String {
        if (contentType.isEmpty()) return ""
        val category = requireNotNull(StoredCategory.find(contentType))
        return " AND kind IN ${kindGroups.getValue(category)}"
    }

    private data class StoredRow(val kind: String, val id: Long, val stamp: Long, val payload: String)

    override suspend fun clearStored(query: Query): RemovedCards {
        require(query.feed == Feed.HISTORY || query.feed == Feed.LATER)
        require(query.contentType.isNotBlank())
        val where = "later=?" + query.storedTypeClause()
        val later = if (query.feed == Feed.LATER) 1 else 0
        val removed = access {
            transaction {
                val previous = query("SELECT kind,id,stamp,payload FROM cards WHERE $where ORDER BY stamp DESC,rowid DESC", later) {
                    StoredRow(it.getString(1), it.getLong(2), it.getLong(3), it.getString(4))
                }
                update("DELETE FROM cards WHERE $where", later)
                previous
            }.also { revision.value++ }
        }
        return RemovedCards(removed.size) {
            access {
                transaction {
                    val present = query("SELECT id FROM cards WHERE $where", later) { it.getLong(1) }
                    removed.missingRecords(present) { it.id }.forEach { row ->
                        update("INSERT OR IGNORE INTO cards VALUES(?,?,?,?,?)", later, row.kind, row.id, row.stamp, row.payload)
                    }
                }
                revision.value++
            }
        }
    }

    override suspend fun list(query: Query, cursor: String?): Page<Work> = access {
        require(query.feed == Feed.HISTORY || query.feed == Feed.LATER)
        val offset = cursor?.toLongOrNull()?.coerceAtLeast(0L) ?: 0
        val rows = query("""
            SELECT c.payload FROM cards c WHERE c.later=?${query.storedTypeClause()}
                AND (c.kind NOT IN $imageKinds OR NOT EXISTS (
                    SELECT 1 FROM cards n WHERE n.later=c.later AND n.kind IN $imageKinds AND n.id=c.id
                        AND (n.stamp > c.stamp OR (n.stamp = c.stamp AND n.rowid > c.rowid))
                ))
            ORDER BY c.stamp DESC, c.rowid DESC LIMIT 41 OFFSET ?""",
            if (query.feed == Feed.LATER) 1 else 0, offset) { it.getString(1) }
        val window = rows.limitedWindow(40)
        Page(window.entries.mapNotNull { raw ->
            runCatching { gson.fromJson(raw, Work::class.java) }.getOrNull().restoredCard()
        }, (offset + window.limit).toString().takeIf { window.hasMore })
    }

    override suspend fun remember(work: Work, later: Boolean) = access {
        require(work.id > 0)
        val bucket = if (later) 1 else 0
        transaction {
            if (work.isImage) update("DELETE FROM cards WHERE later=? AND kind IN $imageKinds AND id=?", bucket, work.id)
            update("INSERT OR REPLACE INTO cards VALUES(?,?,?,?,?)",
                bucket, work.recordKind, work.id, System.currentTimeMillis(), gson.toJson(work))
        }
        revision.value++
        Unit
    }

    override suspend fun changeLater(work: Work, enabled: Boolean): (suspend () -> Unit)? {
        require(work.id > 0 && (work.isImage || work.isNovel))
        val kind = work.recordKind
        val kinds = kindGroups.getValue(requireNotNull(work.category))
        val row = access {
            transaction {
                val previous = query("""
                    SELECT kind,stamp,payload FROM cards WHERE later=1 AND kind IN $kinds AND id=?
                    ORDER BY stamp DESC,rowid DESC LIMIT 1""", work.id) {
                    StoredRow(it.getString(1), work.id, it.getLong(2), it.getString(3))
                }.firstOrNull()
                when {
                    enabled == (previous != null) -> null
                    enabled -> {
                        val saved = StoredRow(kind, work.id, System.currentTimeMillis(), gson.toJson(work))
                        update("INSERT INTO cards VALUES(1,?,?,?,?)", kind, work.id, saved.stamp, saved.payload)
                        saved
                    }
                    else -> {
                        update("DELETE FROM cards WHERE later=1 AND kind IN $kinds AND id=?", work.id)
                        previous
                    }
                }
            }.also { if (it != null) revision.value++ }
        } ?: return null
        return {
            access {
                // 撤销只影响本次写入，绝不以当前卡片代替已移除的原始 JSON 与时间。
                if (enabled) {
                    update("DELETE FROM cards WHERE later=1 AND kind=? AND id=? AND stamp=? AND payload=?",
                        row.kind, row.id, row.stamp, row.payload)
                } else {
                    update("""INSERT OR IGNORE INTO cards SELECT 1,?,?,?,? WHERE NOT EXISTS
                        (SELECT 1 FROM cards WHERE later=1 AND kind IN $kinds AND id=?)""",
                        row.kind, row.id, row.stamp, row.payload, row.id)
                }
                revision.value++
            }
        }
    }

    override suspend fun isLater(work: Work) = access {
        val category = work.category ?: return@access false
        query("SELECT 1 FROM cards WHERE later=1 AND kind IN ${kindGroups.getValue(category)} AND id=? LIMIT 1",
            work.id) { true }.isNotEmpty()
    }

    override suspend fun markSearch(word: String) = access {
        searchTerm(word)?.let { term ->
            update("INSERT OR REPLACE INTO searches VALUES(?,?)", term, System.currentTimeMillis())
        }
        Unit
    }

    override suspend fun recentSearches() = access {
        query("SELECT term FROM searches ORDER BY stamp DESC, rowid DESC LIMIT 60") { it.getString(1) }
    }

    override suspend fun removeSearch(word: String) = access {
        update("DELETE FROM searches WHERE term=?", word.trim())
        Unit
    }

    private fun Connection.searchBookmarks() = decodeSearchHistory(value("savedSearches"), gson) { name ->
        Feed.entries.firstOrNull { it.name == name }?.searchTypeOrNull()
    }

    private fun SavedSearch.asQuery() = Query(type.feed, keyword, filters = filters)

    override suspend fun savedSearches() = access { searchBookmarks().map { it.asQuery() } }

    override suspend fun setSearchSaved(query: Query, saved: Boolean) = access {
        val type = requireNotNull(query.feed.searchTypeOrNull())
        val filters = query.filters ?: SearchFilters()
        val item = savedSearch(requireNotNull(searchTerm(query.text)), type, filters, durationRange(filters.durationBucket) != null)
        val updated = searchBookmarks().withSavedSearch(item, saved)
        set("savedSearches", gson.toJson(updated.map { it.asQuery() }))
    }

    override suspend fun clearSearches() = access {
        update("DELETE FROM searches")
        Unit
    }

    override fun savePosition(place: ReadingPlace) {
        val safe = place.copy(offset = place.offset.coerceAtLeast(0), percentage = place.percentage.coerceIn(0, 100))
        synchronized(pending) {
            if (closing) return
            val key = safe.novelId to safe.sourceKey
            // 同毫秒内两个入口交替翻页时，按最后一次保存的顺序提交。
            pending.remove(key)
            pending[key] = SavedPosition(safe, System.currentTimeMillis())
        }
    }

    // 只取完成任务的路径和 ID，不反序列化整套系列章节。路径有多个归属时用 0 标记冲突。
    private fun Connection.downloadedBookIds(): Map<String, Long> = downloadedBooks ?: query(
        """SELECT json_extract(payload,'$.files[0]') AS path, CASE WHEN count(*)=1 THEN min(id) ELSE 0 END
            FROM downloads WHERE owner=? AND type IN ('novel','series') AND json_valid(payload)
            AND json_extract(payload,'$.owner')=owner AND json_extract(payload,'$.state')='done'
            AND json_array_length(payload,'$.files')=1 GROUP BY path""", owner,
    ) { row -> row.getString(1)?.let { it to row.getLong(2) } }.filterNotNull().toMap().also { downloadedBooks = it }

    private fun Connection.positionKeys(id: Long, source: String, modified: Long?): PositionKeys {
        if (modified == null) return PositionKeys(id)
        val separate = PositionKeys(id, since = modified)
        val download = downloadedBookIds()[source]
        if (download != null && (download <= 0 || id != 0L && id != download)) return separate
        // 旧版或已移除的下载只剩路径。不同的正 ID 不能互为别名。
        val saved = query("SELECT id, stamp FROM positions WHERE source=? AND id>0 AND (? IS NULL OR id=?) LIMIT 2",
            source, download, download) { it.getLong(1) to it.getLong(2) }
        if (saved.size > 1) return separate
        val previous = saved.singleOrNull()
        // 文件比下载进度新，可能已被另一本书替换。保留原行，停止跨入口关联。
        if (previous != null && previous.second < modified) return separate
        val candidate = download ?: previous?.first ?: id
        if (candidate <= 0L || id != 0L && id != candidate) return separate
        return PositionKeys(candidate, alias = 0L, since = modified)
    }

    private fun Connection.writePosition(row: SavedPosition) {
        with(row.place) {
            update("""INSERT INTO positions(id,source,offset,title,stamp,percentage,cover,series,chapter)
                VALUES(?,?,?,?,?,?,?,?,?) ON CONFLICT(id,source) DO UPDATE SET offset=excluded.offset,
                title=excluded.title, stamp=excluded.stamp, percentage=excluded.percentage,
                cover=excluded.cover, series=excluded.series, chapter=excluded.chapter""",
                novelId, sourceKey, offset, title, row.stamp, percentage, coverUrl, seriesId, chapterOrder)
        }
    }

    private fun place(row: ResultSet) = ReadingPlace(
        row.getLong("id"), row.getString("source"), row.getInt("offset"), row.getString("title"),
        row.getInt("percentage"), row.getString("cover"), row.getLong("series"), row.getInt("chapter"),
    )

    private suspend fun modifiedTime(source: String) = if (source.isDocument()) {
        runInterruptible(Dispatchers.IO) { fileModified(source) }
    } else null

    private fun pendingDocuments(snapshot: PositionSnapshot): List<String> {
        val paths = snapshot.keys.mapNotNull { (id, path) -> path.takeIf { id == 0L && it.isDocument() } }
        if (paths.isEmpty()) return emptyList()
        val local = snapshot.keys.filter { it.first > 0 }.mapTo(mutableSetOf()) { it.second }
        return synchronized(lock) {
            if (db.isClosed) return emptyList()
            val downloads = db.downloadedBookIds()
            val unknown = paths.filterNot { it in downloads || it in local }
            if (unknown.isNotEmpty()) {
                local += db.query("SELECT DISTINCT source FROM positions WHERE id>0 AND source IN (SELECT value FROM json_each(?))",
                    gson.toJson(unknown)) { it.getString(1) }
            }
            paths.filter { it in downloads || it in local }
        }
    }

    // 锁外检查路径期间可能又翻页、清除或提交过进度，只处理仍在等待的同一份快照。
    private fun Connection.drainPositions(snapshot: PositionSnapshot, modified: Map<String, Long?>) {
        val current = synchronized(pending) { snapshot.filter { (key, row) -> pending[key] === row } }
        if (current.isEmpty()) return
        transaction {
            for (row in current.values) {
                val place = row.place
                val id = if (place.novelId == 0L) positionKeys(0, place.sourceKey, modified[place.sourceKey]).id
                    else place.novelId
                writePosition(if (id == place.novelId) row else row.copy(place = place.copy(novelId = id)))
            }
        }
        synchronized(pending) {
            current.forEach { (key, row) -> if (pending[key] === row) pending.remove(key) }
        }
    }

    override suspend fun flushPositions() = access(flush = true) { }

    override suspend fun readingPlace(id: Long, source: String): ReadingPlace? {
        val modified = modifiedTime(source)
        return access(flush = source.isDocument()) {
            synchronized(pending) { pending[id to source]?.place }?.let { return@access it }
            val keys = positionKeys(id, source, modified)
            query("SELECT rowid, * FROM positions WHERE source=? AND id IN (?,?)", source, keys.id, keys.alias) {
                val entry = place(it)
                ReadingCandidate(entry, entry.offset, it.getLong("stamp"), it.getLong("rowid"))
            }.latestReading(keys.since)?.copy(novelId = keys.id)
        }
    }

    override suspend fun recentReading(): List<ReadingPlace> = withContext(Dispatchers.IO) {
        var stamp = Long.MAX_VALUE
        var rowId = Long.MAX_VALUE
        flushPositions()
        recentReadings(
            fetch = {
                access {
                    query("""SELECT rowid, * FROM positions WHERE (stamp, rowid) < (?, ?)
                        AND source NOT LIKE 'image:%' AND (source<>'' OR id>0) AND offset>=0
                        ORDER BY stamp DESC, rowid DESC LIMIT ?""", stamp, rowId, READING_BATCH) {
                        stamp = it.getLong("stamp")
                        rowId = it.getLong("rowid")
                        val entry = place(it)
                        ReadingCandidate(entry, entry.offset, stamp, rowId)
                    }
                }
            },
            resolve = resolve@{ candidate ->
                val entry = candidate.value
                val path = entry.sourceKey
                if (ReadingSource.from(path) == ReadingSource.ONLINE) return@resolve entry
                val modified = modifiedTime(path) ?: return@resolve null
                if (!candidate.validSince(modified)) return@resolve null
                val keys = access { positionKeys(entry.novelId, path, modified) }
                entry.copy(novelId = keys.id)
            },
            key = { it.novelId to it.sourceKey },
        )
    }

    override suspend fun removePosition(id: Long, source: String) {
        val modified = modifiedTime(source)
        access(flush = true) {
            val keys = positionKeys(id, source, modified)
            update("DELETE FROM positions WHERE source=? AND id IN (?,?) AND stamp>=?",
                source, keys.id, keys.alias, keys.since)
            revision.value++
        }
    }

    override suspend fun clearOnlinePositions() = access(flush = true) {
        update("DELETE FROM positions WHERE source=''")
        revision.value++
        Unit
    }

    override suspend fun clearHistory() = access {
        update("DELETE FROM cards WHERE later=0")
        revision.value++
        Unit
    }

    override suspend fun batches(): List<AuthorBatch> = access {
        query("SELECT payload FROM config WHERE name LIKE 'author-batch:%'") { result ->
            runCatching { gson.fromJson(result.getString(1), AuthorBatch::class.java) }.getOrNull()
        }.filterNotNull().filter { it.owner == owner }.sortedByDescending { it.progress.id }
    }

    override suspend fun putBatch(batch: AuthorBatch) = access {
        require(batch.owner == owner && batch.progress.id > 0)
        set("author-batch:${batch.progress.id}", gson.toJson(batch))
        Unit
    }

    override suspend fun removeBatch(id: Long) = access {
        update("DELETE FROM config WHERE name=?", "author-batch:$id")
        Unit
    }

    override suspend fun queue(): List<Download> = access {
        query("SELECT type,id,format,scope,payload FROM downloads WHERE owner=? ORDER BY rowid DESC", owner) { result ->
            val row = runCatching { gson.fromJson(result.getString(5), Download::class.java) }.getOrNull()
                ?: return@query null
            val stored = DownloadKey(result.getString(1), result.getLong(2), result.getString(3), result.getString(4))
            val key: DownloadKey? = row.key
            val scope: String? = key?.scope
            // 旧 JSON 缺范围时沿用数据库主键。冲突的记录留在原处，不能换键恢复。
            if (row.owner != owner || key == null || key.id != stored.id || key.type != stored.type ||
                key.format != stored.format || scope != null && scope != stored.scope) return@query null
            val work = row.work.restoredCard(keepPageSlots = true)?.takeIf { it.id == stored.id } ?: return@query null
            val chapters: List<Chapter?>? = row.chapters
            row.copy(
                key = stored, work = work, state = row.state.orEmpty(),
                progress = row.progress.takeIf(Float::isFinite) ?: 0f,
                files = row.files.restoredSlots(),
                chapters = chapters?.map { it?.copy(title = it.title.orEmpty()) ?: return@query null },
            )
        }.filterNotNull()
    }

    override suspend fun put(download: Download) = access {
        require(download.owner == owner)
        val key = download.key
        update("""INSERT INTO downloads VALUES(?,?,?,?,?,?) ON CONFLICT(type,id,format,scope)
            DO UPDATE SET payload=excluded.payload""",
            key.type, key.id, key.format, key.scope, owner, gson.toJson(download))
        if (key.type == "novel" || key.type == "series") downloadedBooks = null
        Unit
    }

    override suspend fun remove(key: DownloadKey) = access {
        update("DELETE FROM downloads WHERE type=? AND id=? AND format=? AND scope=? AND owner=?",
            key.type, key.id, key.format, key.scope, owner)
        if (key.type == "novel" || key.type == "series") downloadedBooks = null
        Unit
    }

    suspend fun exportJson() = access(flush = true) {
        DesktopBackup(gson).encode(this, prefs.value, searchBookmarks())
    }

    suspend fun importJson(json: String) = access(flush = true) {
        val result = DesktopBackup(gson).decode(json, prefs.value)
        transaction {
            result.settings?.let { set("preferences", gson.toJson(it)) }
            result.savedSearches?.let { raw ->
                val merged = mergeSavedSearches(searchBookmarks(), raw)
                if (merged.isNotEmpty()) set("savedSearches", gson.toJson(merged.map { it.asQuery() }))
            }
            for ((group, cards) in result.cards.groupBy { it.second to requireNotNull(it.first.category) }) {
                val (later, category) = group
                val kinds = kindGroups.getValue(category)
                val local = query("SELECT id, MAX(stamp) FROM cards WHERE later=? AND kind IN $kinds GROUP BY id", later) {
                    it.getLong(1) to it.getLong(2)
                }.toMap()
                for ((work, _, stamp) in cards.newerRecords(local, { it.first.id }, { it.third })) {
                    if (work.id in local && work.isImage) {
                        update("DELETE FROM cards WHERE later=? AND kind IN $kinds AND id=?", later, work.id)
                    }
                    update("INSERT OR REPLACE INTO cards VALUES(?,?,?,?,?)", later, work.recordKind, work.id, stamp, gson.toJson(work))
                }
            }
            if (result.searches.isNotEmpty()) {
                val local = query("SELECT term, stamp FROM searches") { it.getString(1) to it.getLong(2) }.toMap()
                for ((term, stamp) in result.searches.newerRecords(local, { it.first }, { it.second })) {
                    update("INSERT OR REPLACE INTO searches VALUES(?,?)", term, stamp)
                }
            }
            if (result.positions.isNotEmpty()) {
                val local = query("SELECT id, stamp FROM positions WHERE source=''") { it.getLong(1) to it.getLong(2) }.toMap()
                result.positions.newerRecords(local, { it.place.novelId }, { it.stamp }, replaceOnEqual = true)
                    .forEach { writePosition(it) }
            }
        }
        result.settings?.let {
            previews.resize(ImageCacheLimit.from(it.imageCacheLimit).bytes)
            prefs.value = it
        }
        revision.value++
        Unit
    }

    override fun close() {
        val snapshot = synchronized(pending) {
            closing = true
            pending.toMap()
        }
        val modified = pendingDocuments(snapshot).associateWith(fileModified)
        synchronized(lock) {
            if (db.isClosed) return
            try {
                db.drainPositions(snapshot, modified)
            } finally {
                runCatching { previews.close() }
                db.close()
            }
        }
    }
}
