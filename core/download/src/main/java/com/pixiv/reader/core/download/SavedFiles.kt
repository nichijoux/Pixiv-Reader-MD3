package com.pixiv.reader.core.download

import android.content.Context
import android.os.Build
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.core.net.toUri
import com.pixiv.reader.core.common.download.pageNumber
import com.pixiv.reader.core.database.dao.DownloadFileRef
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import com.pixiv.reader.core.database.entity.target
import java.io.File
import java.io.InputStream
import java.net.URI
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext

private fun InputStream.fingerprint(active: () -> Unit): String = use {
    val digest = MessageDigest.getInstance("SHA-256")
    readChunks(active) { bytes, count, _ -> digest.update(bytes, 0, count) }
    digest.digest().toHexString()
}

private fun proofFile(root: File, key: String): File =
    File(root, "download-receipts/" + key.byteInputStream().fingerprint {}).also { check(it.inside(root)) }

// Room 旧行没有账号，下载断点在成功后会清除。只在新建文件时签收，恢复或复用不能改变归属。
suspend fun rememberSavedFile(root: File, key: String, path: String, source: File) {
    val owner = downloadOwner() ?: return
    val job = currentCoroutineContext()
    val proof = proofFile(root, key)
    check(proof.parentFile!!.let { it.isDirectory || it.mkdirs() || it.isDirectory })
    val hash = source.inputStream().fingerprint { ensureDownloadActive(job) }
    writePublicationReceipt(proof, "$owner\n$hash\n$path")
}

private fun File.missing() = Files.notExists(toPath(), NOFOLLOW_LINKS)

private fun sameLocation(first: String?, second: String): Boolean {
    if (first == null) return false
    if (first == second) return true
    if (!second.startsWith("content://")) return File(first).normalize() == File(second).normalize()
    if (!first.startsWith("content://")) return false
    val a = URI(first)
    val b = URI(second)
    if (a.authority != b.authority) return false
    return if (b.authority == MediaStore.AUTHORITY) {
        a.path.substringAfterLast('/') == b.path.substringAfterLast('/')
    } else a.path.substringAfter("/document/") == b.path.substringAfter("/document/")
}

private val pageName = Regex("""p_([1-9]\d*)\.jpg""")

internal fun deleteSavedFiles(
    root: File,
    entry: DownloadEntryEntity,
    refs: List<DownloadFileRef>,
    uid: Long,
    active: () -> Unit,
    deleteUri: (String, String) -> Unit,
) {
    require(uid > 0 && entry.target.supported)
    fun DownloadFileRef.sameKey() =
        targetType == entry.targetType && targetId == entry.targetId && format == entry.format && scopeKey == entry.scopeKey
    // 活跃批次也会占用同一主键，尚未生成 localPath 时仍须保护。
    if (refs.count { it.sameKey() } > 1) return
    val others = refs.filterNot { it.sameKey() && it.localPath == entry.localPath }
    val downloads = File(root, "Downloads")
    fun remove(key: String, path: String, source: File? = null, receipt: File? = null) {
        val proof = proofFile(root, key)
        if (proof.missing()) return
        val lines = proof.readLines()
        check(lines.size == 3 && lines[2] == path)
        check(lines[0] == uid.toString())
        val digest = lines[1]
        if (others.any { sameLocation(it.localPath, path) || (source != null && sameLocation(it.localPath, source.path)) }) return
        if (source != null && receipt != null && !source.missing()) {
            check(source.inside(root) && source.isFile && source.inputStream().fingerprint(active) == digest)
        }
        active()
        if (path.startsWith("content://")) {
            deleteUri(path, digest)
        } else {
            val file = File(path)
            check(file.inside(root))
            when {
                source == null -> check(file.parentFile == File(downloads, "novels"))
                receipt != null -> check(file.inside(File(downloads, "illusts")))
                else -> check(file == source)
            }
            if (!file.missing()) {
                check(file.isFile && file.inputStream().fingerprint(active) == digest)
                active()
                Files.deleteIfExists(file.toPath())
            }
        }
        active()
        if (source != null && receipt != null) {
            Files.deleteIfExists(source.toPath())
            Files.deleteIfExists(receipt.toPath())
        }
        Files.deleteIfExists(proof.toPath())
    }

    if (entry.targetType == "novel") {
        // 旧格式或异常范围没有可核对的断点目录，保留导出文件后仅移除记录。
        val cache = checkpointPath(root, entry.targetId, entry.format, entry.scopeKey) ?: return
        val owner = File(cache, ".owner")
        if (!owner.missing()) check(owner.inside(root) && owner.isFile && owner.readText() == uid.toString())
        val files = if (owner.missing()) emptyArray() else checkNotNull(cache.listFiles())
        // 文件发布后索引可能还没写入。只接受唯一的已提交回执，并继续核对账号和内容。
        val published = entry.localPath?.takeIf { it.isNotBlank() } ?: files.singleOrNull {
            it.name.startsWith(".committed_path") && !it.name.endsWith(".tmp") &&
                chapterFile.matches(it.name) && it.inside(root) && it.isFile
        }?.readText()
        if (!published.isNullOrBlank()) remove(entry.target.artifactKey, published)
        if (files.isNotEmpty()) {
            for (file in files) {
                if (file == owner || !chapterFile.matches(file.name) || !file.inside(root) || !file.isFile) continue
                active()
                Files.deleteIfExists(file.toPath())
            }
            if (checkNotNull(cache.listFiles()).singleOrNull() == owner) {
                active()
                Files.deleteIfExists(owner.toPath())
                Files.deleteIfExists(cache.toPath())
            }
        }
        return
    }
    val path = entry.localPath ?: return
    if (entry.deletionPath(root) != path) return
    val target = File(path)
    check(target.inside(root))
    fun gallery(source: File) {
        val owner = File(source.parentFile, ".${source.name}.part.owner")
        if (!owner.missing()) check(owner.inside(root) && owner.isFile && owner.readText() == uid.toString())
        val receipt = File(source.parentFile, ".${source.name}.gallery")
        if (receipt.missing()) return
        check(receipt.inside(root) && receipt.isFile)
        val lines = receipt.readLines()
        check(lines.size == 2 && lines.all { it.isNotBlank() })
        remove(source.path, lines[1], source, receipt)
    }
    if (entry.targetType == "ugoira") {
        if (target.name == "ugoira_${entry.targetId}") return
        if (entry.format == "ZIP") remove(path, path, target) else gallery(target)
        return
    }
    if (target.missing()) return
    val page = DownloadQueue.retryPageIndex(entry.payloadJson, entry.scopeKey)
    val shared = others.filter { it.targetType == "illust" && it.targetId == entry.targetId }
    if (others.any { it !in shared && sameLocation(it.localPath, path) }) return
    // 旧空键可能覆盖整作，也可能只下载了一页。未知范围按整作保护。
    val sharedPages = shared.map { pageNumber(it.scopeKey) ?: return }.toSet()
    for (file in checkNotNull(target.listFiles())) {
        if (!file.name.startsWith(".") || !file.name.endsWith(".gallery")) continue
        val name = file.name.removePrefix(".").removeSuffix(".gallery")
        val index = pageName.matchEntire(name)?.groupValues?.get(1)?.toIntOrNull()?.minus(1) ?: continue
        if (index in sharedPages) continue
        if (page?.let { it == index } ?: (index < entry.pageCount)) gallery(File(target, name))
    }
}

private val mediaItem = Regex("""content://media/(external|external_primary)/(images/media|video/media|downloads)/[1-9]\d*""")

internal fun deletePublishedUri(context: Context, path: String, digest: String, active: () -> Unit) {
    val resolver = context.contentResolver
    val uri = path.toUri()
    val media = mediaItem.matches(path)
    val columns = if (media && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        arrayOf(MediaStore.MediaColumns.OWNER_PACKAGE_NAME)
    } else {
        check(uri.authority != MediaStore.AUTHORITY && DocumentsContract.isTreeUri(uri) &&
            DocumentsContract.isDocumentUri(context, uri) &&
            DocumentsContract.getDocumentId(uri) != DocumentsContract.getTreeDocumentId(uri))
        if (resolver.persistedUriPermissions.none {
                it.isReadPermission && it.isWritePermission && it.uri.authority == uri.authority &&
                    DocumentsContract.isTreeUri(it.uri) &&
                    DocumentsContract.getTreeDocumentId(it.uri) == DocumentsContract.getTreeDocumentId(uri)
            }) throw SecurityException()
        arrayOf(DocumentsContract.Document.COLUMN_MIME_TYPE)
    }
    checkNotNull(resolver.query(uri, columns, null, null, null)).use {
        if (!it.moveToFirst()) return
        check(it.count == 1 && !it.isNull(0))
        if (media) check(it.getString(0) == context.packageName)
        else check(it.getString(0) != DocumentsContract.Document.MIME_TYPE_DIR)
    }
    check(checkNotNull(resolver.openInputStream(uri)).fingerprint(active) == digest)
    active()
    if (media) check(resolver.delete(uri, null, null) == 1)
    else check(DocumentsContract.deleteDocument(resolver, uri))
}
