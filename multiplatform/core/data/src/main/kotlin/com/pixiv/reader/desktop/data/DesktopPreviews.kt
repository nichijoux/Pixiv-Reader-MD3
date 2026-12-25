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
    private var payloadBytes: Long? = null
    private var dataVersion = -1L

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
            payloadBytes = null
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
                if (expectedGeneration == generation && bytes.size <= quota) {
                    // 先在同一快照中扣掉旧值，事务提交成功后再公布新总量。
                    payloadBytes = transaction {
                        val replaced = query("SELECT length(payload) FROM preview WHERE id=?", id) {
                            it.getLong(1)
                        }.firstOrNull() ?: 0L
                        val total = totalBytes() - replaced + bytes.size
                        update("INSERT OR REPLACE INTO preview VALUES(?,?,?)", id, bytes, now())
                        trim(total)
                    }
                }
            }
        }
    }

    @Synchronized
    internal fun resize(limit: Long) {
        require(limit > 0)
        quota = limit
        if (db != null || Files.exists(file)) optional {
            payloadBytes = transaction { trim(totalBytes()) }
        }
    }

    private fun Connection.totalBytes(): Long {
        // SQLite 只在其他连接提交后改变本连接的 data_version。重开或外部写入后重新校准。
        val version = query("PRAGMA data_version") { it.getLong(1) }.single()
        if (version != dataVersion) {
            dataVersion = version
            payloadBytes = null
        }
        return payloadBytes ?: query("SELECT coalesce(sum(length(payload)),0) FROM preview") { it.getLong(1) }.single()
    }

    private fun Connection.trim(total: Long): Long {
        if (total <= quota) return total
        var remaining = total
        var count = 0
        // 沿时间索引只读到足够释放配额的位置。相同时间仍优先淘汰 rowid 较小的记录。
        prepareStatement("SELECT length(payload) FROM preview ORDER BY used, rowid").use { statement ->
            statement.executeQuery().use { rows ->
                while (remaining > quota && rows.next()) {
                    remaining -= rows.getLong(1)
                    count++
                }
            }
        }
        update("""DELETE FROM preview WHERE rowid IN (
            SELECT rowid FROM preview ORDER BY used, rowid LIMIT ?)""", count)
        return remaining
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
        payloadBytes = null
        // 在持锁期间重查使用时间，保留扫描后被重新使用的图片。
        if (onlyExpired) database().update("DELETE FROM preview WHERE used < ?", now() - MAX_AGE)
        else database().update("DELETE FROM preview")
        val after = usage().first
        payloadBytes = after
        return before - after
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
