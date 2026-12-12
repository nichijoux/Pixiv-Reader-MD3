package com.pixiv.reader.core.network.novel

import com.pixiv.api.model.Novel

fun interface NovelDownloadLauncher {
    suspend fun enqueue(novel: Novel, seriesId: Long?, format: String, ownerUid: Long): Boolean
}
