package com.pixiv.reader.core.network.novel

import com.pixiv.api.model.Novel
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.download.NovelExports
import com.pixiv.reader.core.common.download.exportRange
import com.pixiv.reader.core.common.download.novelScopeKey
import kotlinx.coroutines.CancellationException

fun interface NovelDownloadLauncher {
    // 观察端必须使用实际入队的分册键。null 表示同一任务已存在，单本的键为空串。
    suspend fun enqueue(novel: Novel, seriesId: Long?, chapterIds: List<Long>, format: String, ownerUid: Long): String?
}

suspend fun NovelDownloadLauncher.submitExport(
    anchor: Novel,
    selected: SeriesSelection<Novel>?,
    format: String,
    owner: Long,
    exports: NovelExports,
    queuedMessage: Int,
): UiMessage? {
    val series = if (selected == null) null else anchor.series?.id?.takeIf { it > 0L } ?: return null
    val ids = selected?.takeUnless { it.whole }?.chapters?.map(Novel::id).orEmpty()
    if (selected?.whole == false && ids.isEmpty()) return null
    val range = selected.exportRange { novelScopeKey(series, ids) }
    if (exports.status(format, range)?.active == true) return null
    return try {
        val scope = enqueue(anchor, series, ids, format, owner)
        UiMessage(if (scope == null) CoreR.string.core_msg_batch_selected_all_done else queuedMessage)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        UiMessage(CoreR.string.core_msg_action_failed, listOf(e.message.orEmpty()))
    }
}
