package com.pixiv.reader.desktop.download

import com.pixiv.reader.core.common.download.matchesChapters
import com.pixiv.reader.core.novel.export.planExportChapters
import com.pixiv.reader.core.novel.export.ChapterCheckpoints
import com.pixiv.reader.shared.Download
import com.pixiv.reader.core.novel.codec.NovelDocumentCodec
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.shared.BookSource
import com.pixiv.reader.shared.Chapter
import com.pixiv.reader.shared.chapterScope
import com.pixiv.reader.shared.Work

internal fun orderedSeries(chapters: List<Chapter>): List<Chapter> {
    require(chapters.size in 1..5000)
    return requireNotNull(planExportChapters(chapters.sortedBy(Chapter::order), null, Chapter::id))
}

// 恢复只校验保存的目录与原范围，不从当前目录重新选章或重写下载主键。
internal fun Download.exportChapters(): List<Chapter>? {
    require(key.id == work.id)
    if (key.type == "novel") {
        require(chapters == null && key.scope.isEmpty())
        return null
    }
    require(key.type == "series" && work.seriesId == key.id)
    val plan = orderedSeries(requireNotNull(chapters))
    require(key.scope.isEmpty() || matchesChapters(key.scope, plan, Chapter::id) { it.chapterScope() })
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
    fun item(index: Int) = series.copy(id = chapters[index].id, title = chapters[index].title)
    val cache = ChapterCheckpoints(
        file = { _, id -> staging.part("chapter-$id.part").toFile() },
        decode = { index, text -> NovelDocumentCodec.decode(text, checkpoint = true)?.let { item(index) to it } },
        encode = { _, document -> NovelDocumentCodec.encode(document) },
        identify = Work::id,
        maxBytes = 64L * 1024 * 1024,
    )
    return cache.read(chapters.map(Chapter::id), checkConnection, { done, count -> progress(.9f * done / count) }) { index, id ->
        item(index) to source.readForExport(id).document
    }
}
