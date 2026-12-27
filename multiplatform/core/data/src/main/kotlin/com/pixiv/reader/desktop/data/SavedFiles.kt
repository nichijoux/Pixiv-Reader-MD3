package com.pixiv.reader.desktop.data

import com.google.gson.JsonParser
import com.pixiv.reader.shared.Download
import com.pixiv.reader.shared.DownloadKey
import com.pixiv.reader.shared.UnverifiedFiles
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes
import java.security.MessageDigest
import java.sql.Connection
import java.sql.DriverManager
import java.util.HexFormat

private fun Path.attributes() = Files.readAttributes(this, BasicFileAttributes::class.java, NOFOLLOW_LINKS)

internal fun Path.fingerprint(): String {
    val before = attributes()
    check(before.isRegularFile && toRealPath() == this && before.size() > 0)
    val digest = MessageDigest.getInstance("SHA-256")
    Files.newInputStream(this, NOFOLLOW_LINKS).buffered().use { stream ->
        val buffer = ByteArray(65536)
        while (true) {
            val count = stream.read(buffer)
            if (count < 0) break
            digest.update(buffer, 0, count)
        }
    }
    val after = attributes()
    check(before.fileKey() == after.fileKey() && before.creationTime() == after.creationTime() &&
        before.lastModifiedTime() == after.lastModifiedTime() && before.size() == after.size())
    return "${before.fileKey()}:${before.creationTime()}:${before.lastModifiedTime()}:${HexFormat.of().formatHex(digest.digest())}"
}

private fun Connection.references(exclude: Download?): Set<Path> = buildSet {
    // 损坏的卡片可能仍引用文件，不能只遍历可显示的队列。
    query("SELECT type,id,format,scope,owner,payload FROM downloads") { row ->
        val key = DownloadKey(row.getString(1), row.getLong(2), row.getString(3), row.getString(4))
        if (exclude?.key != key || exclude.owner != row.getLong(5)) {
            val json = JsonParser.parseString(row.getString(6)).asJsonObject
            fun reference(name: String) {
                if (name.isNotBlank()) add(Path.of(name).also { check(it.isAbsolute) })
            }
            json.get("files")?.takeUnless { it.isJsonNull }?.asJsonArray?.forEach {
                if (!it.isJsonNull) reference(it.asString)
            }
            json.get("staging")?.takeUnless { it.isJsonNull }?.let { reference(it.asString) }
        }
    }
}

private fun Path.sameFile(other: Path) =
    this == other || !Files.notExists(other) && Files.isSameFile(this, other)

internal fun Connection.deleteSavedFiles(
    directory: Path, row: Download, legacyTarget: (Int, Path) -> Boolean,
    confirmed: Map<Path, String>, active: () -> Boolean,
) {
    val references = references(row).toMutableSet()
    Files.newDirectoryStream(directory.parent).use { accounts ->
        for (account in accounts) {
            if (account == directory || account.fileName.toString().toLongOrNull() == null) continue
            check(account.attributes().isDirectory)
            val db = account.resolve("library.db")
            if (Files.notExists(db, NOFOLLOW_LINKS)) continue
            check(db.attributes().isRegularFile)
            DriverManager.getConnection("jdbc:sqlite:${db.toUri()}?mode=ro").use {
                references.addAll(it.references(null))
            }
        }
    }
    row.staging?.let { name ->
        val staging = Path.of(name)
        check(references.none { it.startsWith(staging) || Files.exists(staging) && staging.sameFile(it) })
    }
    val key = row.key
    val proofs = query("""SELECT slot,path,part,fingerprint FROM saved_files
        WHERE type=? AND id=? AND format=? AND scope=? AND owner=?""",
        key.type, key.id, key.format, key.scope, row.owner) {
        it.getInt(1) to Triple(it.getString(2), Path.of(it.getString(3)), it.getString(4))
    }.toMap()
    // 先收集整批旧文件，等待确认时不持有事务，也不提前删除有凭据的页。
    val pending = mutableMapOf<Path, String>()
    val targets = mutableMapOf<Path, String>()
    for ((index, name) in row.files.withIndex()) {
        if (name.isBlank()) continue
        val file = Path.of(name)
        check(file.isAbsolute && file.normalize() == file)
        if (Files.notExists(file, NOFOLLOW_LINKS)) continue
        check(file.attributes().isRegularFile && file.toRealPath() == file)
        if (references.any(file::sameFile)) continue
        check(file !in targets && file !in pending)
        // 已登记的文件始终使用发布时的凭据，不能以人工确认绕过替换检测。
        val proof = proofs[index]
        if (proof != null) {
            val (saved, part, digest) = proof
            check(saved == name && Files.notExists(part, NOFOLLOW_LINKS))
            targets[file] = digest
        } else {
            check(active() && row.state == "done" && row.staging == null && legacyTarget(index, file))
            if (confirmed.isEmpty()) {
                pending[file] = file.fingerprint()
            } else {
                targets[file] = checkNotNull(confirmed[file])
            }
        }
    }
    if (pending.isNotEmpty()) throw UnverifiedFiles(pending)
    for ((file, fingerprint) in targets) {
        check(active() && file.fingerprint() == fingerprint && active())
        Files.deleteIfExists(file)
    }
}
