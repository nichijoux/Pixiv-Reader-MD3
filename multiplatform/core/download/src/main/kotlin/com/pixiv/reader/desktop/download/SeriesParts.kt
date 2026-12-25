package com.pixiv.reader.desktop.download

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
            NovelDocumentCodec.decode(Files.readString(file))?.takeIf {
                it.blocks.isNotEmpty() && it.textLength == it.fullText.length
            }
        } else null
        val document = cached ?: source.read(chapter.id, "").document.also {
            require(it.blocks.isNotEmpty())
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
