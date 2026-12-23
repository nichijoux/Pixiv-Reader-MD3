package com.pixiv.reader.desktop.data

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.pixiv.reader.core.common.config.ImageCacheLimit
import com.pixiv.reader.core.common.format.NovelFileNameTemplate
import com.pixiv.reader.core.common.model.StorageUsage
import com.pixiv.reader.shared.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.sql.Connection
import java.sql.DriverManager
import java.sql.ResultSet

private val Work.recordKind get() = if (isImage) Kind.ILLUST.name else kind.name

private val pageType = object : TypeToken<Page<Work>>() {}.type

internal fun Preferences.normalized() = copy(
    language = language.takeIf { it in listOf("system", "zh", "zh-TW", "en", "ja") } ?: "system",
    theme = theme.takeIf { it in listOf("light", "dark") } ?: "system",
    columns = columns.takeIf { it in 2..6 } ?: 0,
    portraitColumns = portraitColumns?.let { if (it in 2..6) it else 0 },
    bottomNavBarStyle = bottomNavBarStyle.takeIf { it in 0..1 } ?: 0,
    thumbQuality = thumbQuality.takeIf { it in 0..1 } ?: 0,
    originalWifiOnly = !originalQuality && originalWifiOnly,
    viewerOrientation = viewerOrientation.takeIf { it in 0..2 } ?: 0,
    novelDefaultTab = novelDefaultTab.takeIf { it in 0..1 } ?: 0,
    novelDefaultLanguage = novelDefaultLanguage.takeIf { it in 0..2 } ?: 0,
    followSortMode = followSortMode.takeIf { it in 0..3 } ?: 0,
    imageCacheLimit = ImageCacheLimit.from(imageCacheLimit).value,
    fileTemplate = fileTemplate.orEmpty(),
    novelFileTemplate = novelFileTemplate.orEmpty().ifBlank { NovelFileNameTemplate.DEFAULT_SINGLE },
    seriesFileTemplate = seriesFileTemplate.orEmpty().ifBlank { NovelFileNameTemplate.DEFAULT_SERIES },
    readerSize = readerSize.coerceIn(14, 24),
    readerTheme = readerTheme.coerceIn(0, 3),
    readerMode = readerMode.coerceIn(0, 2),
    readerDualMode = readerDualMode?.takeIf { it in 0..3 },
    readerWeight = readerWeight.coerceIn(100, 900),
    readerIndent = readerIndent.coerceIn(0, 4),
    paragraphSpacing = if (paragraphSpacing.isFinite()) paragraphSpacing.coerceIn(0f, 2f) else 0.6f,
    readerBrightness = if (readerBrightness.isFinite()) readerBrightness.coerceIn(0.05f, 1f) else 1f,
    readerManualBrightness = if (readerManualBrightness.isFinite()) readerManualBrightness.coerceIn(0.05f, .99f) else .7f,
    lineSpacing = if (lineSpacing.isFinite()) lineSpacing.coerceIn(-1f, 1f) else .45f,
    letterSpacing = if (letterSpacing.isFinite()) letterSpacing.coerceIn(-.5f, .5f) else 0f,
    convert = convert.coerceIn(0, 2),
    scale = if (scale.isFinite()) scale.coerceIn(0.75f, 2f) else 1f,
    fontFamily = fontFamily.takeIf { it in listOf("serif", "sans", "mono", "custom") } ?: "serif",
    mirror = mirror.trim().lowercase(), proxyHost = proxyHost.trim(),
    mutedTags = mutedTags.orEmpty().filterNotNull().map(String::trim).filter(String::isNotBlank).distinct(),
    commentFilterRules = commentFilterRules.orEmpty().filterNotNull().map(String::trim).filter(String::isNotBlank).distinct(),
    blockedNames = blockedNames.orEmpty().filterKeys { it > 0 && it in blockedUsers.orEmpty() },
    blockedUsers = blockedUsers.orEmpty().filterNotNull().filter { it > 0 }.distinct(),
    blockedWorks = blockedWorks.orEmpty().filterTo(mutableSetOf()) { value ->
        value.substringBefore(':') in setOf("illust", "novel") && (value.substringAfter(':').toLongOrNull() ?: 0) > 0
    },
)

/** 每个账号独立文件。单连接串行提交，切换账号后旧库即使还有回调也无法写入新库。 */
class DesktopLibrary(root: Path, val owner: Long) : Library, QueueStore, AutoCloseable {
    private val gson = Gson()
    private val lock = Any()
    private val pending = mutableMapOf<Pair<Long, String>, SavedPosition>()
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

    private suspend fun <T> access(block: Connection.() -> T): T = withContext(Dispatchers.IO) {
        synchronized(lock) {
            check(!db.isClosed)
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
        val (total, expired) = previews.usage()
        StorageUsage(
            downloads = files.sumOf(::localSize),
            checkpoints = 0L,
            orphaned = expired,
            databases = listOf("library.db", "library.db-wal", "library.db-shm").sumOf { localSize(directory.resolve(it)) },
            fonts = localSize(directory.resolve("reader-font.bin")),
            other = 0L,
            reclaimable = expired,
            cache = total - expired,
        )
    }

    override suspend fun clearCache() = access {
        previews.clear(onlyExpired = false)
        update("DELETE FROM config WHERE name LIKE 'snapshot:%'")
        Unit
    }

    override suspend fun cleanUnused() = access { previews.clear(onlyExpired = true) }

    override suspend fun restore(query: Query): Page<Work>? = access {
        value("snapshot:${gson.toJson(query)}")?.let { gson.fromJson<Page<Work>>(it, pageType) }
    }

    override suspend fun snapshot(query: Query, content: Page<Work>) = access {
        set("snapshot:${gson.toJson(query)}", gson.toJson(content))
    }

    private fun Query.storedTypeClause(): String = when (contentType) {
        "" -> ""
        "illust" -> " AND kind NOT IN ('NOVEL', 'USER')"
        "user" -> " AND kind='USER'"
        "novel" -> " AND kind='NOVEL'"
        else -> error("Unknown history category")
    }

    private data class StoredRow(val kind: String, val id: Long, val stamp: Long, val payload: String)

    override suspend fun clearStored(query: Query): RemovedCards {
        require(query.feed == Feed.HISTORY || query.feed == Feed.LATER)
        require(query.contentType.isNotBlank())
        val where = "later=?" + query.storedTypeClause()
        val later = if (query.feed == Feed.LATER) 1 else 0
        val removed = access {
            transaction {
                val previous = query("SELECT kind,id,stamp,payload FROM cards WHERE $where ORDER BY stamp,rowid", later) {
                    StoredRow(it.getString(1), it.getLong(2), it.getLong(3), it.getString(4))
                }
                update("DELETE FROM cards WHERE $where", later)
                previous
            }.also { revision.value++ }
        }
        return RemovedCards(removed.size) {
            access {
                transaction {
                    // 用户可能已经重新浏览同一作品，撤销只能恢复缺失项。
                    removed.forEach { row ->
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
        val rows = query("SELECT payload FROM cards WHERE later=?${query.storedTypeClause()} ORDER BY stamp DESC, rowid DESC LIMIT 41 OFFSET ?",
            if (query.feed == Feed.LATER) 1 else 0, offset) { it.getString(1) }
        Page(rows.take(40).mapNotNull { raw ->
            runCatching { gson.fromJson(raw, Work::class.java) }.getOrNull()
        }, (offset + 40).toString().takeIf { rows.size > 40 })
    }

    override suspend fun remember(work: Work, later: Boolean) = access {
        require(work.id > 0)
        store(work, later, System.currentTimeMillis())
        revision.value++
        Unit
    }

    private fun Connection.store(work: Work, later: Boolean, stamp: Long) {
        update("INSERT OR REPLACE INTO cards VALUES(?,?,?,?,?)",
            if (later) 1 else 0, work.recordKind, work.id, stamp, gson.toJson(work))
    }

    override suspend fun forget(work: Work, later: Boolean) = access {
        update("DELETE FROM cards WHERE later=? AND kind=? AND id=?", if (later) 1 else 0, work.recordKind, work.id)
        revision.value++
        Unit
    }

    override suspend fun isLater(work: Work) = access {
        query("SELECT 1 FROM cards WHERE later=1 AND kind=? AND id=?", work.recordKind, work.id) { true }.isNotEmpty()
    }

    override suspend fun markSearch(word: String) = access {
        if (word.isNotBlank()) {
            update("INSERT OR REPLACE INTO searches VALUES(?,?)", word.trim(), System.currentTimeMillis())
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

    private fun Connection.searchBookmarks(): List<Query> = value("savedSearches")?.let { raw ->
        runCatching {
            gson.fromJson(raw, Array<Query>::class.java).filter {
                it.feed in setOf(Feed.SEARCH, Feed.SEARCH_NOVELS, Feed.SEARCH_USERS) && it.text.isNotBlank()
            }.take(20)
        }.getOrNull()
    }.orEmpty()

    override suspend fun savedSearches() = access { searchBookmarks() }

    override suspend fun setSearchSaved(query: Query, saved: Boolean) = access {
        require(query.feed in setOf(Feed.SEARCH, Feed.SEARCH_NOVELS, Feed.SEARCH_USERS) && query.text.isNotBlank())
        // 保存相对日期和原始搜索词，重新打开时按当日及当前会员权限重新生成请求。
        val item = Query(query.feed, query.text.trim(), filters = query.filters)
        val other = searchBookmarks().filterNot { it == item }
        set("savedSearches", gson.toJson(if (saved) (listOf(item) + other).take(20) else other))
    }

    override suspend fun clearSearches() = access {
        update("DELETE FROM searches")
        Unit
    }

    override fun savePosition(place: ReadingPlace) {
        val safe = place.copy(offset = place.offset.coerceAtLeast(0), percentage = place.percentage.coerceIn(0, 100))
        synchronized(pending) {
            if (!closing) pending[safe.novelId to safe.sourceKey] = SavedPosition(safe, System.currentTimeMillis())
        }
    }

    private fun Connection.writePosition(row: SavedPosition, importing: Boolean = false) {
        val newer = if (importing) " WHERE excluded.stamp>=positions.stamp" else ""
        with(row.place) {
            update("""INSERT INTO positions(id,source,offset,title,stamp,percentage,cover,series,chapter)
                VALUES(?,?,?,?,?,?,?,?,?) ON CONFLICT(id,source) DO UPDATE SET offset=excluded.offset,
                title=excluded.title, stamp=excluded.stamp, percentage=excluded.percentage,
                cover=excluded.cover, series=excluded.series, chapter=excluded.chapter""" + newer,
                novelId, sourceKey, offset, title, row.stamp, percentage, coverUrl, seriesId, chapterOrder)
        }
    }

    private fun place(row: ResultSet) = ReadingPlace(
        row.getLong("id"), row.getString("source"), row.getInt("offset"), row.getString("title"),
        row.getInt("percentage"), row.getString("cover"), row.getLong("series"), row.getInt("chapter"),
    )

    // UI 翻页只改内存。定时提交、切换账号和关闭窗口共用同一个串行写入点。
    private fun Connection.drainPositions() {
        val snapshot = synchronized(pending) { pending.toMap() }
        if (snapshot.isEmpty()) return
        transaction {
            snapshot.values.forEach { writePosition(it) }
        }
        synchronized(pending) {
            snapshot.forEach { (key, row) -> if (pending[key] === row) pending.remove(key) }
        }
    }

    override suspend fun flushPositions() = access { drainPositions() }

    override suspend fun readingPlace(id: Long, source: String) = access {
        synchronized(pending) { pending[id to source]?.place }
            ?: query("SELECT * FROM positions WHERE id=? AND source=?", id, source, row = ::place).firstOrNull()
    }

    override suspend fun recentReading(): List<ReadingPlace> {
        val rows = access {
            drainPositions()
            query("""SELECT * FROM positions WHERE source NOT LIKE 'image:%'
                ORDER BY stamp DESC, rowid DESC LIMIT 100""", row = ::place)
        }
        return withContext(Dispatchers.IO) {
            rows.asSequence().filter { row ->
                if (row.sourceKey.isEmpty()) row.novelId > 0L
                else runCatching { Files.isRegularFile(Path.of(row.sourceKey)) }.getOrDefault(false)
            }.take(20).toList()
        }
    }

    override suspend fun removePosition(id: Long, source: String) = access {
        drainPositions()
        update("DELETE FROM positions WHERE id=? AND source=?", id, source)
        revision.value++
        Unit
    }

    override suspend fun clearOnlinePositions() = access {
        drainPositions()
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
        query("SELECT payload FROM downloads WHERE owner=? ORDER BY rowid DESC", owner) { result ->
            runCatching { gson.fromJson(result.getString(1), Download::class.java) }.getOrNull()
        }.filterNotNull().filter { it.owner == owner }
    }

    override suspend fun put(download: Download) = access {
        require(download.owner == owner)
        val key = download.key
        update("""INSERT INTO downloads VALUES(?,?,?,?,?,?) ON CONFLICT(type,id,format,scope)
            DO UPDATE SET payload=excluded.payload""",
            key.type, key.id, key.format, key.scope, owner, gson.toJson(download))
        Unit
    }

    override suspend fun remove(key: DownloadKey) = access {
        update("DELETE FROM downloads WHERE type=? AND id=? AND format=? AND scope=? AND owner=?",
            key.type, key.id, key.format, key.scope, owner)
        Unit
    }

    suspend fun exportJson() = access {
        drainPositions()
        DesktopBackup(gson).encode(this, prefs.value)
    }

    suspend fun importJson(json: String) = access {
        val result = DesktopBackup(gson).decode(json, prefs.value)
        drainPositions()
        transaction {
            result.settings?.let { set("preferences", gson.toJson(it)) }
            // 与 Android 的 newerRecords、mergeOnlineProgress 保持一致，导入顺序不能回退进度。
            result.cards.forEach { (work, later, stamp) ->
                update("""INSERT INTO cards VALUES(?,?,?,?,?) ON CONFLICT(later,kind,id)
                    DO UPDATE SET payload=excluded.payload, stamp=excluded.stamp WHERE excluded.stamp>cards.stamp""",
                    later, work.recordKind, work.id, stamp, gson.toJson(work))
            }
            result.searches.forEach { (term, stamp) ->
                update("""INSERT INTO searches VALUES(?,?) ON CONFLICT(term)
                    DO UPDATE SET stamp=excluded.stamp WHERE excluded.stamp>searches.stamp""", term, stamp)
            }
            result.positions.forEach { writePosition(it, importing = true) }
        }
        result.settings?.let {
            previews.resize(ImageCacheLimit.from(it.imageCacheLimit).bytes)
            prefs.value = it
        }
        revision.value++
        Unit
    }

    override fun close() = synchronized(lock) {
        if (db.isClosed) return@synchronized
        synchronized(pending) { closing = true }
        try {
            db.drainPositions()
        } finally {
            runCatching { previews.close() }
            db.close()
        }
    }
}
