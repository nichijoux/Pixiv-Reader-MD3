package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.common.download.completeFile
import com.pixiv.reader.core.common.download.publishAvailable
import com.pixiv.reader.core.novel.export.stageExport
import java.io.IOException
import java.io.OutputStream
import java.nio.file.DirectoryNotEmptyException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path

private val ownedPart = Regex("""(?:book|animation|image-[0-9]+|chapter-[0-9]+)\.part""")

// 随机目录与下载记录一起保留。整组、单页和重建的同名任务各自拥有不同的断点。
internal class DownloadStaging private constructor(val path: Path) {
    fun part(name: String): Path {
        require(ownedPart.matches(name))
        return path.resolve(name).also {
            require(!Files.exists(it, NOFOLLOW_LINKS) || Files.isRegularFile(it, NOFOLLOW_LINKS))
        }
    }

    // 未移动的 book.part 是预记目标尚未发布的证据，失败时必须保留它。
    suspend fun writeBook(
        checkConnection: () -> Unit,
        write: suspend (OutputStream) -> Unit,
        saved: suspend (Path) -> Unit,
    ) {
        val target = part("book.part")
        stageExport(target.toFile(), checkConnection, keepOnFailure = true, write = write) { saved(target) }
    }

    suspend fun <T : Any> publish(part: Path, name: String, reserve: suspend (Path) -> T): T {
        require(part.parent == path && Files.isRegularFile(part, NOFOLLOW_LINKS) && completeFile(Files.size(part)))
        return publishAvailable(name) { candidate ->
            val dest = path.parent.resolve(candidate)
            if (Files.exists(dest, NOFOLLOW_LINKS)) return@publishAvailable null
            val entry = reserve(dest)
            try {
                Files.move(part, dest)
                entry
            } catch (_: FileAlreadyExistsException) {
                null
            }
        } ?: throw IOException("No free filename")
    }

    fun discard() {
        try {
            discardStrict()
        } catch (_: IOException) {
            // 仅移除记录或完成发布时保持原有的尽力清理行为。
        }
    }

    fun discardStrict() {
        Files.newDirectoryStream(path).use { files ->
            for (file in files) {
                if (ownedPart.matches(file.fileName.toString()) && Files.isRegularFile(file, NOFOLLOW_LINKS)) {
                    Files.deleteIfExists(file)
                }
            }
        }
        try {
            Files.deleteIfExists(path)
        } catch (_: DirectoryNotEmptyException) {
            // 删除记录时不能递归清理用户在目录中额外放置的文件。
        }
    }

    companion object {
        fun create(directory: Path, uid: Long) =
            DownloadStaging(Files.createTempDirectory(directory, ".pixiv-$uid-"))

        fun reopen(path: String?, uid: Long, strict: Boolean = false): DownloadStaging? {
            if (path == null) return null
            val target = Path.of(path)
            val suffix = target.fileName.toString().removePrefix(".pixiv-$uid-")
            require(suffix.isNotEmpty() && suffix.all { it in '0'..'9' } && suffix != target.fileName.toString())
            if (!Files.exists(target, NOFOLLOW_LINKS)) {
                check(!strict || Files.notExists(target, NOFOLLOW_LINKS))
                return null
            }
            require(target.isAbsolute && Files.isDirectory(target, NOFOLLOW_LINKS) && target.toRealPath() == target)
            return DownloadStaging(target)
        }
    }
}
