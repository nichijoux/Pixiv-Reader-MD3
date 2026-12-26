package com.pixiv.reader.core.common.download

import com.pixiv.reader.core.database.entity.DownloadStatus
import com.pixiv.reader.core.network.novel.SeriesSelection

// 系列按系列 ID 投影，不能用作为下载锚点的某册 ID 与单篇互锁。
// null 表示单篇，空串表示全系列，部分分册沿用宿主的选择键。
data class NovelExports(
    val novelId: Long? = null,
    val seriesId: Long? = null,
    private val tasks: Map<DownloadTarget, DownloadStatus> = emptyMap(),
) {
    val active get() = tasks.values.any { it.active }
    val headline get() = tasks.entries.minByOrNull { it.value.priority }

    fun status(format: String, seriesScope: String?): DownloadStatus? {
        val id = if (seriesScope == null) novelId else seriesId
        val type = if (seriesScope == null) "novel" else "series"
        return tasks[DownloadTarget(type, id ?: return null, format, seriesScope.orEmpty())]
    }

    fun forSelection(novel: Long?, series: Long?) =
        if (novelId == novel && seriesId == series) this else NovelExports(novel, series)
}

inline fun <T> novelExports(
    novelId: Long?,
    seriesId: Long?,
    rows: List<T>,
    target: (T) -> DownloadTarget?,
    status: (T) -> String,
): NovelExports {
    val tasks = mutableMapOf<DownloadTarget, DownloadStatus>()
    for (row in rows) {
        val state = DownloadStatus.read(status(row)) ?: continue
        if (state == DownloadStatus.DONE) continue
        val key = target(row) ?: continue
        if (key.id <= 0 || key.format.isEmpty()) continue
        when (key.type) {
            "novel" -> if (key.id != novelId || key.scope.isNotEmpty()) continue
            "series" -> if (key.id != seriesId) continue
            else -> continue
        }
        // 不同入口的旧记录可能指向同一系列。仍在执行的任务优先于先前失败。
        if (tasks[key]?.active != true) tasks[key] = state
    }
    return NovelExports(novelId, seriesId, tasks)
}

// 单本、整系列和分册的页面筛选值不同，分册键仍由宿主按原契约编码。
inline fun <T> SeriesSelection<T>?.exportRange(partial: (List<T>) -> String): String? = when {
    this == null -> null
    whole -> ""
    else -> partial(chapters)
}

inline fun <T> matchesChapters(
    scope: String,
    chapters: List<T>,
    id: (T) -> Long,
    encode: (List<T>) -> String,
): Boolean = chapters.isNotEmpty() && chapters.all { id(it) > 0L } && scope == encode(chapters)
