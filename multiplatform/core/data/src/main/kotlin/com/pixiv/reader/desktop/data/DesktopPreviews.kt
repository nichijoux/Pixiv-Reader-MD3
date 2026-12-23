package com.pixiv.reader.desktop.data

import java.net.URI
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 只保存本账号已解码成功的静态预览。下载、原图、带签名的链接及其他站点不入库。 */
class DesktopPreviews internal constructor(
    private val file: Path,
    private val now: () -> Long = System::currentTimeMillis,
) : AutoCloseable {
    private var db: Connection? = null
    private var closed = false
    private var quota = 0L

    @Volatile
    var generation = 0L
        private set

    private fun database(): Connection {
        check(!closed)
        db?.let { return it }
        if (Files.isSymbolicLink(file)) throw SQLException("Invalid cache location")
        val connection = DriverManager.getConnection("jdbc:sqlite:${file.toAbsolutePath()}")
        try {
            connection.createStatement().use { it.execute("PRAGMA auto_vacuum=FULL") }
            connection.update("CREATE TABLE IF NOT EXISTS preview (id BLOB PRIMARY KEY, payload BLOB NOT NULL, used INTEGER NOT NULL)")
            connection.update("CREATE INDEX IF NOT EXISTS by_time ON preview(used)")
            db = connection
            return connection
        } catch (e: Throwable) {
            connection.close()
            throw e
        }
    }

    private fun key(url: String): ByteArray? {
        if (url.length > 2048) return null
        val uri = runCatching { URI(url) }.getOrNull() ?: return null
        if (uri.scheme != "https" || uri.rawAuthority != "i.pximg.net" ||
            uri.rawQuery != null || uri.rawFragment != null || uri.normalize() != uri) return null
        val path = uri.rawPath ?: return null
        if (!PREVIEW.matches(path)) return null
        return MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
    }

    // 缓存为可选加速层，磁盘只读或表损坏时仍允许正常联网浏览。
    private fun <T> optional(action: Connection.() -> T): T? = synchronized(this) {
        if (closed) return@synchronized null
        try {
            database().action()
        } catch (_: SQLException) {
            null
        }
    }

    suspend fun read(url: String): ByteArray? {
        val id = key(url) ?: return null
        return withContext(Dispatchers.IO) {
            optional {
                val payload = query("SELECT payload FROM preview WHERE id=? AND length(payload)<=?", id, ENTRY_LIMIT) {
                    it.getBytes(1)
                }.firstOrNull()
                if (payload != null) update("UPDATE preview SET used=? WHERE id=?", now(), id)
                payload
            }
        }
    }

    suspend fun write(url: String, bytes: ByteArray, expectedGeneration: Long) {
        if (bytes.size !in 1..ENTRY_LIMIT) return
        val id = key(url) ?: return
        withContext(Dispatchers.IO) {
            optional {
                if (expectedGeneration == generation && bytes.size <= quota) transaction {
                    update("INSERT OR REPLACE INTO preview VALUES(?,?,?)", id, bytes, now())
                    trim()
                }
            }
        }
    }

    @Synchronized
    internal fun resize(limit: Long) {
        require(limit > 0)
        quota = limit
        if (db != null || Files.exists(file)) optional { transaction { trim() } }
    }

    private fun Connection.trim() {
        val total = query("SELECT coalesce(sum(length(payload)),0) FROM preview") { it.getLong(1) }.single()
        if (total <= quota) return
        // 一次删掉超额的最老项目，避免每删一张图就重算全表。
        update("""DELETE FROM preview WHERE rowid IN (
            SELECT rid FROM (
                SELECT rowid AS rid, sum(length(payload)) OVER (ORDER BY used DESC, rowid DESC) AS running
                FROM preview
            ) WHERE running > ?)""", quota)
    }

    @Synchronized
    internal fun usage(): Pair<Long, Long> {
        if (db == null && !Files.exists(file)) return 0L to 0L
        return database().query("""SELECT coalesce(sum(length(payload)),0),
            coalesce(sum(CASE WHEN used < ? THEN length(payload) ELSE 0 END),0) FROM preview""",
            now() - MAX_AGE) { it.getLong(1) to it.getLong(2) }.single()
    }

    @Synchronized
    internal fun clear(onlyExpired: Boolean): Long {
        if (!onlyExpired) generation++
        if (db == null && !Files.exists(file)) return 0L
        val before = usage().first
        // 在持锁期间重查使用时间，保留扫描后被重新使用的图片。
        if (onlyExpired) database().update("DELETE FROM preview WHERE used < ?", now() - MAX_AGE)
        else database().update("DELETE FROM preview")
        return before - usage().first
    }

    @Synchronized
    override fun close() {
        closed = true
        db?.close()
        db = null
    }

    private companion object {
        const val ENTRY_LIMIT = 4 * 1024 * 1024
        const val MAX_AGE = 30L * 24 * 60 * 60 * 1000
        val PREVIEW = Regex("/(?:c/[a-zA-Z0-9_x-]+/)?(?:img-master|novel-cover-master|user-profile|custom-thumb)/[a-zA-Z0-9_/-]+[.](?:jpe?g|png|webp)")
    }
}
