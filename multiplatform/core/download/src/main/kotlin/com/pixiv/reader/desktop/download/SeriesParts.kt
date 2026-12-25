package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.novel.export.planExportChapters
import com.pixiv.reader.core.novel.export.isCompleteChapter
import com.pixiv.reader.shared.Download
import com.pixiv.reader.core.novel.codec.NovelDocumentCodec
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.shared.BookSource
import com.pixiv.reader.shared.Chapter
import com.pixiv.reader.shared.Work
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.StandardOpenOption.*

internal fun orderedSeries(chapters: List<Chapter>): List<Chapter> {
    require(chapters.size in 1..5000)
    return requireNotNull(planExportChapters(chapters.sortedBy(Chapter::order), null, Chapter::id))
}

internal fun List<Chapter>.chapterScope() = joinToString(",", prefix = "chapters:") { it.id.toString() }

// 恢复只校验保存的目录与原范围，不从当前目录重新选章或重写下载主键。
internal fun Download.exportChapters(): List<Chapter>? {
    require(key.id == work.id)
    if (key.type == "novel") {
        require(chapters == null && key.scope.isEmpty())
        return null
    }
    require(key.type == "series" && work.seriesId == key.id)
    val plan = orderedSeries(requireNotNull(chapters))
    require(key.scope.isEmpty() || key.scope == plan.chapterScope())
    return plan
}

/** 按原目录顺序读取，重启时仅重新请求缺失或不完整的分册。 */
internal suspend fun readSeries(
    source: BookSource,
    series: Work,
    chapters: List<Chapter>,
    staging: DownloadStaging,
    checkConnection: () -> Unit,
    progress: (Float) -> Unit,
): List<Pair<Work, NovelDocument>> {
    var remaining = 64L * 1024 * 1024
    return chapters.mapIndexed { index, chapter ->
        currentCoroutineContext().ensureActive()
        val file = staging.part("chapter-${chapter.id}.part")
        val cached = if (Files.isRegularFile(file, NOFOLLOW_LINKS) && Files.size(file) in 1..remaining) {
            try {
                NovelDocumentCodec.decode(Files.readString(file))?.takeIf { it.isCompleteChapter() }
            } catch (_: java.nio.charset.CharacterCodingException) {
                null
            }
        } else null
        val document = cached ?: source.read(chapter.id, "").document.also {
            require(it.isCompleteChapter())
            val bytes = NovelDocumentCodec.encode(it).toByteArray()
            require(bytes.size <= remaining)
            checkConnection()
            Files.write(file, bytes, CREATE, TRUNCATE_EXISTING, WRITE, NOFOLLOW_LINKS)
        }
        remaining -= Files.size(file)
        progress(0.9f * (index + 1) / chapters.size)
        series.copy(id = chapter.id, title = chapter.title) to document
    }
}
