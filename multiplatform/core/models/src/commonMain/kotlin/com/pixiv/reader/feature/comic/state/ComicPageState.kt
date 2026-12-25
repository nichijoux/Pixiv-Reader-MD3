package com.pixiv.reader.feature.comic.state

import com.pixiv.reader.core.common.LoadState
import com.pixiv.reader.core.common.model.ComicChapter
import com.pixiv.reader.core.common.model.ComicChapterEntry
import com.pixiv.reader.core.common.model.ComicTile

enum class ComicRankingMode { WEEKLY, POPULARITY }

data class ComicRankingPage(
    val labels: List<String> = emptyList(),
    val selectedMode: ComicRankingMode = ComicRankingMode.WEEKLY,
    val selectedLabel: String? = null,
    val loadState: LoadState<List<ComicTile>> = LoadState.Loading,
)

data class ComicChaptersPage(
    val ascending: Boolean = true,
    val loadState: LoadState<List<ComicChapterEntry>> = LoadState.Loading,
) {
    // 首话提示和目录条目任一标记为受限时都不得放行。
    fun readableChapter(id: Long, first: ComicChapter?): ComicChapter? {
        if (id <= 0L) return null
        val hint = first?.takeIf { it.id == id }
        val row = (loadState as? LoadState.Content)?.data?.firstOrNull { it.episode?.id == id }
        if (row == null) return hint?.takeIf { it.isReadable }
        if (!row.canRead(first)) return null
        val chapter = row.episode ?: return null
        return if (chapter.viewerPath == null && hint?.viewerPath != null) chapter.copy(viewerPath = hint.viewerPath)
            else chapter
    }
}

fun ComicChapterEntry.canRead(first: ComicChapter?): Boolean =
    readable && (first == null || first.id != episode?.id || first.isReadable)

internal val ComicChapterEntry.readable: Boolean
    get() = state == "readable" && episode?.let { it.id > 0L && it.isReadable } == true

fun ComicChapter.officialPage(): String? {
    val path = viewerPath ?: return null
    if (!isReadable || id <= 0L || path.substringBefore('?') != "/viewer/stories/$id") return null
    if (path.any { it.isWhitespace() || it.isISOControl() || it == '\\' || it == '#' }) return null
    return "https://comic.pixiv.net$path"
}
