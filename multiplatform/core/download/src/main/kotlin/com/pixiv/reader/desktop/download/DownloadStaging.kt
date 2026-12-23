package com.pixiv.reader.desktop.download

import java.io.IOException
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import kotlin.io.path.extension
import kotlin.io.path.nameWithoutExtension

private val reservedName = Regex("""(?i)(?:con|prn|aux|nul|com[0-9¹²³]|lpt[0-9¹²³])""")
private val ownedPart = Regex("""(?:book|animation|image-[0-9]+|chapter-[0-9]+)\.part""")

internal fun safeSegment(name: String): String {
    val segment = name.map { if (it.isISOControl()) '_' else it }.joinToString("").trimEnd('.', ' ')
    require(segment.isNotBlank() && segment.none { it in "\\/:*?\"<>|" })
    return if (reservedName.matches(segment.substringBefore('.').trimEnd())) "_$segment" else segment
}

// 随机目录与下载记录一起保留。整组、单页和重建的同名任务各自拥有不同的断点。
internal class DownloadStaging private constructor(val path: Path) {
    fun part(name: String): Path {
        require(ownedPart.matches(name))
        return path.resolve(name).also {
            require(!Files.exists(it, NOFOLLOW_LINKS) || Files.isRegularFile(it, NOFOLLOW_LINKS))
        }
    }

    fun publish(part: Path, name: String): Path {
        require(part.parent == path && Files.isRegularFile(part, NOFOLLOW_LINKS))
        val file = path.parent.resolve(safeSegment(name))
        for (n in 0..9999) {
            val dest = if (n == 0) file else file.resolveSibling("${file.nameWithoutExtension} ($n).${file.extension}")
            try {
                return Files.move(part, dest)
            } catch (_: FileAlreadyExistsException) {
                // 保留用户现有的文件，尝试下一个可用名称。
            }
        }
        throw IOException("No free filename")
    }

    fun discard() {
        try {
            Files.newDirectoryStream(path).use { files ->
                for (file in files) {
                    if (ownedPart.matches(file.fileName.toString()) && Files.isRegularFile(file, NOFOLLOW_LINKS)) {
                        Files.deleteIfExists(file)
                    }
                }
            }
            Files.deleteIfExists(path)
        } catch (_: IOException) {
            // 删除记录时不能递归清理用户在目录中额外放置的文件。
        }
    }

    companion object {
        fun create(directory: Path, uid: Long) =
            DownloadStaging(Files.createTempDirectory(directory, ".pixiv-$uid-"))

        fun reopen(path: String?, uid: Long): DownloadStaging? {
            if (path == null) return null
            val target = Path.of(path)
            val suffix = target.fileName.toString().removePrefix(".pixiv-$uid-")
            require(suffix.isNotEmpty() && suffix.all { it in '0'..'9' } && suffix != target.fileName.toString())
            if (!Files.exists(target, NOFOLLOW_LINKS)) return null
            require(target.isAbsolute && Files.isDirectory(target, NOFOLLOW_LINKS) && target.toRealPath() == target)
            return DownloadStaging(target)
        }
    }
}
