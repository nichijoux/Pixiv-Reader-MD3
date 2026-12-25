package com.pixiv.reader.core.network.novel

import com.pixiv.api.model.Novel

fun interface NovelDownloadLauncher {
    // 观察端必须使用实际入队的分册键。null 表示同一任务已存在，单本的键为空串。
    suspend fun enqueue(novel: Novel, seriesId: Long?, chapterIds: List<Long>, format: String, ownerUid: Long): String?
}
