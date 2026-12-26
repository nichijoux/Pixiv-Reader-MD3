package com.pixiv.reader.feature.user.data

import com.pixiv.reader.core.common.download.DownloadPageScope
import com.pixiv.reader.core.common.media.LocalImagePages
import com.pixiv.reader.core.database.entity.DownloadEntryEntity
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal data class LocalIllustPage(val number: Int, val file: File)

internal class LocalIllustPages(
    val title: String? = null,
    val pages: List<LocalIllustPage> = emptyList(),
    total: Int = 0,
    val singlePage: Boolean = false,
) {
    val order = LocalImagePages(pages.map { it.number }, total, singlePage)
    val total get() = order.total

    // 进度跟随作品目录删除，单页任务不能改写整作位置。
    private val progress = if (singlePage || pages.size < 2) null
        else pages.first().file.parentFile?.resolve(".last-read")

    val initialIndex = order.restore(progress?.let { file ->
        runCatching { file.readText().toIntOrNull() }.getOrNull()
    } ?: 1)

    fun savePosition(index: Int) {
        val file = progress ?: return
        val number = order.number(index) ?: return
        if (file.parentFile?.isDirectory != true) return
        runCatching {
            val temp = File(file.parentFile, ".last-read.tmp")
            temp.writeText(number.toString())
            try {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}

private val PAGE_NAME = Regex("""p_([1-9][0-9]*)\.jpg""")

internal fun DownloadEntryEntity.useLocalImages(): Boolean =
    targetType == "illust" && (status == DownloadEntryEntity.STATUS_DONE || !localPath.isNullOrBlank())

internal fun localIllustPages(
    filesDir: File,
    entry: DownloadEntryEntity?,
    coverOnly: Boolean = false,
): LocalIllustPages {
    if (entry == null || !entry.useLocalImages()) return LocalIllustPages()
    val missing = LocalIllustPages(title = entry.title)
    return runCatching {
        val dir = filesDir.canonicalFile.resolve("Downloads/pixiv_${entry.targetId}")
        if (!dir.isDirectory || dir.canonicalFile != dir) return missing
        val path = entry.localPath
        if (!path.isNullOrBlank() && File(path).canonicalFile != dir) return missing
        val singleNumber = DownloadPageScope.pageIndex(entry.payloadJson?.takeIf { it.isNotBlank() }, entry.scopeKey)
            ?.let { Math.addExact(it, 1) }
        fun page(number: Int): LocalIllustPage? {
            if (entry.pageCount > 0 && number > entry.pageCount) return null
            // 强制重下会先保留同名旧成品，因此只跳过 .part 本身。
            val file = dir.resolve("p_$number.jpg")
            if (!file.isFile || !file.canRead() || file.length() <= 0 || file.canonicalFile != file) return null
            return LocalIllustPage(number, file)
        }
        fun available() = dir.list().orEmpty().asSequence()
            .mapNotNull { PAGE_NAME.matchEntire(it)?.groupValues?.get(1)?.toIntOrNull() }
            .sorted().mapNotNull(::page)
        val pages = when {
            singleNumber != null -> listOfNotNull(page(singleNumber))
            coverOnly -> listOfNotNull(page(1) ?: available().firstOrNull())
            else -> available().toList()
        }
        LocalIllustPages(
            title = entry.title,
            pages = pages,
            total = entry.pageCount,
            singlePage = singleNumber != null,
        )
    }.getOrDefault(missing)
}
