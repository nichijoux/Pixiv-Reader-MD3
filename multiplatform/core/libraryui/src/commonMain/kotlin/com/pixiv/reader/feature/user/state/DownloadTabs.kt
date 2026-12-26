package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.ui.UiStringId
import com.pixiv.reader.shared.resources.*

/** 作品段涵盖插画/漫画/动图，小说段含 txt/epub/md/pdf/docx。 */
enum class DownloadFilter(val labelRes: UiStringId, val types: List<String>) {
    ILLUST(Res.string.user_label_works, listOf("illust", "ugoira")),
    NOVEL(Res.string.user_label_novels, listOf("novel")),
}

fun <T> downloadFormats(
    entries: List<T>,
    type: (T) -> String,
    format: (T) -> String,
): Map<DownloadFilter, List<String>> = DownloadFilter.entries.associateWith { tab ->
    entries.asSequence().filter { type(it) in tab.types }.map(format).distinct().sorted().toList()
}
