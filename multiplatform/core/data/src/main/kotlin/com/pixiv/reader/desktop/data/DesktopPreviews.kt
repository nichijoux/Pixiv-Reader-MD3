package com.pixiv.reader.desktop.data

import com.pixiv.reader.core.common.media.ImageCache
import com.pixiv.reader.core.common.media.ImageRequests
import com.pixiv.reader.core.common.media.imageCache
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.sql.Statement
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class PreviewScan(
    val bytes: Long,
    val expired: Long,
    val cutoff: Long,
    val version: Long,
    val generation: Long,
    val replacements: Long,
) {
    fun permits(next: PreviewScan) = version == next.version && generation == next.generation &&
        replacements == next.replacements && next.expired <= expired && next.cutoff <= cutoff
}

/** 只保存本账号已解码成功的静态预览。下载、原图、带签名的链接及其他站点不入库。 */
class DesktopPreviews internal constructor(
    private val file: Path,
    private val now: () -> Long = System::currentTimeMillis,
) : AutoCloseable {
    val requests = ImageRequests()
    private var db: Connection? = null
    private var closed = false
    private var quota = 0L
    private var payloadBytes: Long? = null
    private var dataVersion = -1L
    private var replacements = 0L
    private class Hit(val row: Long, val previous: Long, val used: Long)
    private class Access {
        var users = 0
        val hits = mutableMapOf<ByteBuffer, Hit>()
    }

    private val path = file.toAbsolutePath().normalize()
    // 同一库的另一个连接也可能触发裁剪，按路径共享尚未提交的访问时间。
    private lateinit var access: Access

    @Volatile
    var generation = 0L
        private set

    private fun database(): Connection {
        check(!closed)
        db?.let { return it }
        if (Files.isSymbolicLink(file)) throw SQLException("Invalid cache location")
        val connection = DriverManager.getConnection("jdbc:sqlite:${file.toAbsolutePath()}")
        try {
            // 新库必须先设 FULL 再切换日志。重复设置也会申请写锁，旧库有读者时应直接复用。
            if (connection.query("PRAGMA auto_vacuum") { it.getInt(1) }.single() != 1) {
                connection.createStatement().use { it.execute("PRAGMA auto_vacuum=FULL") }
            }
            connection.whenIdle {
                if (connection.query("PRAGMA journal_mode=WAL") { it.getString(1) }.single() == "wal") {
                    execute("PRAGMA journal_size_limit=4194304")
                }
            }
            connection.update("CREATE TABLE IF NOT EXISTS preview (id BLOB PRIMARY KEY, payload BLOB NOT NULL, used INTEGER NOT NULL)")
            connection.update("CREATE INDEX IF NOT EXISTS by_time ON preview(used)")
            access = checkNotNull(open.compute(path) { _, old -> (old ?: Access()).apply { users++ } })
            db = connection
            return connection
        } catch (e: Throwable) {
            connection.close()
            throw e
        }
    }

    // 切换日志和回收空间都不应阻塞在其他读者上，正常写入仍保留驱动原有的等待时间。
    private fun Connection.whenIdle(action: Statement.() -> Unit) {
        val timeout = query("PRAGMA busy_timeout") { it.getInt(1) }.single()
        createStatement().use { sql ->
            try {
                sql.execute("PRAGMA busy_timeout=0")
                sql.action()
            } catch (_: SQLException) {
                // 忙锁或只读时保留原日志，后续自动检查点仍然生效。
            } finally {
                sql.execute("PRAGMA busy_timeout=$timeout")
            }
        }
    }

    private fun key(url: String): ByteArray? {
        if (imageCache(url) != ImageCache.PREVIEW) return null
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

    private fun <T> Connection.withHits(flush: Boolean = true, block: Connection.() -> T): T = synchronized(access) {
        val result = transaction {
            if (flush && access.hits.isNotEmpty()) {
                // 外部连接替换或更新过的行不能再套用旧命中。
                prepareStatement("UPDATE preview SET used=? WHERE id=? AND rowid=? AND used=?").use { statement ->
                    for ((key, hit) in access.hits) {
                        statement.setLong(1, hit.used)
                        statement.setBytes(2, key.array())
                        statement.setLong(3, hit.row)
                        statement.setLong(4, hit.previous)
                        statement.addBatch()
                    }
                    statement.executeBatch()
                }
            }
            block()
        }
        access.hits.clear()
        result
    }

    suspend fun read(url: String): ByteArray? {
        val id = key(url) ?: return null
        return withContext(Dispatchers.IO) {
            optional {
                synchronized(access) {
                    val payload = query("SELECT payload,rowid,used FROM preview WHERE id=? AND length(payload)<=?", id, ENTRY_LIMIT) {
                        val key = ByteBuffer.wrap(id)
                        if (access.hits.size < HIT_LIMIT || key in access.hits) {
                            access.hits[key] = Hit(it.getLong(2), it.getLong(3), now())
                        }
                        it.getBytes(1)
                    }.firstOrNull()
                    if (access.hits.size >= HIT_LIMIT) optional { withHits {} }
                    payload
                }
            }
        }
    }

    @JvmOverloads
    suspend fun write(url: String, bytes: ByteArray, expectedGeneration: Long, checkActive: () -> Unit = {}) {
        if (bytes.size !in 1..ENTRY_LIMIT) return
        val id = key(url) ?: return
        withContext(Dispatchers.IO) {
            val caller = currentCoroutineContext()
            fun validate() {
                caller.ensureActive()
                checkActive()
            }
            optional {
                if (expectedGeneration == generation && bytes.size <= quota) {
                    // 先在同一快照中扣掉旧值，事务提交成功后再公布新总量。
                    var replaced = 0L
                    payloadBytes = withHits {
                        replaced = query("SELECT length(payload) FROM preview WHERE id=?", id) {
                            it.getLong(1)
                        }.firstOrNull() ?: 0L
                        val total = totalBytes() - replaced + bytes.size
                        val used = now()
                        validate()
                        update("INSERT OR REPLACE INTO preview VALUES(?,?,?)", id, bytes, used)
                        // 代次由当前锁保护，取消和换连接仍可与裁剪并发。失效时连同旧图和命中一起回滚。
                        trim(total).also { validate() }
                    }
                    // SQLite data_version 只反映外部提交，同连接等长替换也需要使旧确认失效。
                    if (replaced > 0L) replacements++
                }
            }
        }
    }

    @Synchronized
    internal fun resize(limit: Long) {
        require(limit > 0)
        quota = limit
        if (db != null || Files.exists(file)) optional {
            var before = 0L
            payloadBytes = withHits {
                before = totalBytes()
                trim(before)
            }
            if (before > quota) whenIdle { execute("PRAGMA wal_checkpoint(TRUNCATE)") }
        }
    }

    private fun Connection.totalBytes(): Long {
        val version = dataVersion()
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

    private fun Connection.measure(cutoff: Long): PreviewScan {
        val version = dataVersion()
        return query("""SELECT coalesce(sum(length(payload)),0),
            coalesce(sum(CASE WHEN used < ? THEN length(payload) ELSE 0 END),0) FROM preview""",
            cutoff) { PreviewScan(it.getLong(1), it.getLong(2), cutoff, version, generation, replacements) }.single()
    }

    @Synchronized
    internal fun inspect(): PreviewScan {
        val cutoff = now() - MAX_AGE
        if (db == null && !Files.exists(file)) return PreviewScan(0, 0, cutoff, -1, generation, replacements)
        return database().withHits { measure(cutoff) }
    }

    internal fun usage() = inspect().let { it.bytes to it.expired }

    internal suspend fun clear(onlyExpired: Boolean, confirmed: PreviewScan? = null): Long = withContext(Dispatchers.IO) {
        val caller = currentCoroutineContext()
        synchronized(this@DesktopPreviews) {
            if (!onlyExpired) generation++
            if (db == null && !Files.exists(file)) return@synchronized 0L
            payloadBytes = null
            var remaining: Long? = null
            val removed = database().withHits(flush = onlyExpired || confirmed != null) {
                // 确认后只能缩小过期范围。另一个连接提交或缓存已重建时，等待重新扫描。
                val cutoff = minOf(now() - MAX_AGE, confirmed?.cutoff ?: Long.MAX_VALUE)
                val before = measure(cutoff)
                caller.ensureActive()
                if (confirmed != null && !confirmed.permits(before)) return@withHits 0L
                if (onlyExpired) update("DELETE FROM preview WHERE used < ?", cutoff)
                else update("DELETE FROM preview")
                val after = measure(cutoff)
                caller.ensureActive()
                remaining = after.bytes
                dataVersion = after.version
                before.bytes - after.bytes
            }
            payloadBytes = remaining
            if (removed > 0) database().whenIdle { execute("PRAGMA wal_checkpoint(TRUNCATE)") }
            removed
        }
    }

    @Synchronized
    override fun close() {
        if (closed) return
        generation++
        if (db != null) optional {
            synchronized(access) { if (access.hits.isNotEmpty()) withHits {} }
        }
        closed = true
        if (db != null) open.computeIfPresent(path) { _, shared -> shared.takeIf { --it.users > 0 } }
        db?.close()
        db = null
    }

    private companion object {
        val open = ConcurrentHashMap<Path, Access>()
        const val HIT_LIMIT = 32
        const val ENTRY_LIMIT = 4 * 1024 * 1024
        const val MAX_AGE = 30L * 24 * 60 * 60 * 1000
    }
}
