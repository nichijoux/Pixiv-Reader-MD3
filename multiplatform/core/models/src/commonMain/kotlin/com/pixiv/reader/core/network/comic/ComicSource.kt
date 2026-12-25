package com.pixiv.reader.core.network.comic

import com.pixiv.reader.core.common.model.ComicChapterEntry
import com.pixiv.reader.core.common.model.ComicDetails
import com.pixiv.reader.core.common.model.ComicFront
import com.pixiv.reader.core.common.model.ComicTile

// 只读站点数据与章节阅读分开。宿主保留连接生命周期及各自的阅读入口。
interface ComicSource {
    suspend fun front(): ComicFront
    suspend fun labels(): List<String>
    suspend fun rankings(label: String, weekly: Boolean): List<ComicTile>
    suspend fun find(text: String, page: Int): List<ComicTile?>
    suspend fun work(id: Long): ComicDetails
    suspend fun chapters(id: Long, ascending: Boolean): List<ComicChapterEntry>
}
