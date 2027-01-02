package com.pixiv.reader.desktop.data

import java.sql.Connection
import java.sql.PreparedStatement
import java.sql.ResultSet

private fun PreparedStatement.bind(values: Array<out Any?>) {
    values.forEachIndexed { index, value -> setObject(index + 1, value) }
}

internal fun Connection.update(sql: String, vararg args: Any?) = prepareStatement(sql).use { statement ->
    statement.bind(args)
    statement.executeUpdate()
}

// 批量恢复仍按原有顺序逐条执行，复用预编译语句，不在驱动中另存一整批参数。
internal fun <T> Connection.updateEach(sql: String, rows: Collection<T>, values: (T) -> Array<out Any?>?) {
    if (rows.isEmpty()) return
    prepareStatement(sql).use { statement ->
        for (row in rows) {
            val args = values(row) ?: continue
            statement.clearParameters()
            statement.bind(args)
            statement.executeUpdate()
        }
    }
}

internal fun <T> Connection.query(sql: String, vararg args: Any?, row: (ResultSet) -> T): List<T> =
    prepareStatement(sql).use { statement ->
        statement.bind(args)
        statement.executeQuery().use { result ->
            buildList { while (result.next()) add(row(result)) }
        }
    }

// 只反映其他连接的提交，本连接的写入仍需主动更新或使缓存失效。
internal fun Connection.dataVersion() = query("PRAGMA data_version") { it.getLong(1) }.single()

internal fun <T> Connection.transaction(block: Connection.() -> T): T {
    autoCommit = false
    try {
        val result = block()
        commit()
        return result
    } catch (e: Throwable) {
        rollback()
        throw e
    } finally {
        autoCommit = true
    }
}

internal fun Connection.initialize() {
    val version = query("PRAGMA user_version") { it.getInt(1) }.single()
    check(version in 0..2) { "Unsupported desktop database version" }
    createStatement().use { statement ->
        statement.execute("PRAGMA journal_mode=WAL")
        statement.execute("PRAGMA busy_timeout=3000")
    }
    if (version == 0) transaction {
        update("CREATE TABLE config (name TEXT PRIMARY KEY, payload TEXT NOT NULL)")
        update("""CREATE TABLE cards (
            later INTEGER NOT NULL, kind TEXT NOT NULL, id INTEGER NOT NULL, stamp INTEGER NOT NULL,
            payload TEXT NOT NULL, PRIMARY KEY(later, kind, id))""")
        update("CREATE INDEX cards_order ON cards(later, stamp DESC)")
        update("CREATE TABLE searches (term TEXT PRIMARY KEY, stamp INTEGER NOT NULL)")
        update("""CREATE TABLE positions (
            id INTEGER NOT NULL, source TEXT NOT NULL, offset INTEGER NOT NULL, title TEXT NOT NULL,
            stamp INTEGER NOT NULL, PRIMARY KEY(id, source))""")
        update("""CREATE TABLE downloads (
            type TEXT NOT NULL, id INTEGER NOT NULL, format TEXT NOT NULL, scope TEXT NOT NULL,
            owner INTEGER NOT NULL, payload TEXT NOT NULL, PRIMARY KEY(type, id, format, scope))""")
        update("PRAGMA user_version=1")
    }
    if (version < 2) transaction {
        update("ALTER TABLE positions ADD COLUMN percentage INTEGER NOT NULL DEFAULT 0")
        update("ALTER TABLE positions ADD COLUMN cover TEXT")
        update("ALTER TABLE positions ADD COLUMN series INTEGER NOT NULL DEFAULT 0")
        update("ALTER TABLE positions ADD COLUMN chapter INTEGER NOT NULL DEFAULT 0")
        update("CREATE INDEX positions_order ON positions(stamp DESC)")
        update("PRAGMA user_version=2")
    }
    update("CREATE INDEX IF NOT EXISTS positions_source ON positions(source, id)")
}
