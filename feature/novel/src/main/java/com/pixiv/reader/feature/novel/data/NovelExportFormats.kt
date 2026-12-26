package com.pixiv.reader.feature.novel.data

import com.pixiv.api.model.Novel
import com.pixiv.reader.core.novel.export.ExportBook
import com.pixiv.reader.core.novel.export.ExportChapter
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.util.htmlToPlainText

internal fun List<Pair<Novel, NovelDocument>>.exportBook(seriesTitle: String?): ExportBook {
    val first = first().first
    return ExportBook(
        first.id, first.user?.name.orEmpty(), first.caption?.let(::htmlToPlainText).orEmpty(),
        map { (novel, document) -> ExportChapter(novel.title.orEmpty(), document) },
        seriesTitle,
        // Android 单本也可能带系列元数据，纯文本仍以首章为书名。
        textTitle = first.title.orEmpty(),
        includeChapterTitles = size > 1,
    )
}
