package com.pixiv.reader.shared

import com.pixiv.reader.core.data.UserBlocks
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import kotlinx.coroutines.flow.MutableStateFlow
import com.pixiv.reader.core.network.comic.ComicSource
import com.pixiv.reader.core.network.fanbox.FanboxSource

data class Comment(val id: Long, val author: Creator, val text: String, val date: String, val replies: Boolean, val stamp: String?,
    val replyTo: String? = null)
data class Sticker(val id: Long, val url: String)
data class Chapter(val id: Long, val title: String, val order: Int, val wordCount: Int = 0)
class SearchImage(val name: String, val jpeg: ByteArray)
typealias SourceResults = com.pixiv.reader.core.network.search.SourceResults
typealias SourceSearchException = com.pixiv.reader.core.network.search.SourceSearchException

interface Catalog : BrowseCatalog<Work>, RelationSource, UserBlocks, CommentSource<Comment, Sticker> {
    suspend fun detail(work: Work): Work
    val premium: Boolean
    val translations: Translations
    val comics: ComicSource
    val fanbox: FanboxSource
    suspend fun mutedHistory(): MutedHistory
    suspend fun fillSeries(
        target: MutableStateFlow<Map<Long, SeriesDetailInfo>>,
        ids: List<Long>,
        novels: Boolean,
    )
    suspend fun marker(novelId: Long): Int?
    suspend fun mark(novelId: Long, page: Int?)
    suspend fun animation(id: Long): AnimationInfo
    suspend fun sourceThumbnail(url: String): ByteArray
    suspend fun findSources(image: SearchImage, key: String): SourceResults
}
