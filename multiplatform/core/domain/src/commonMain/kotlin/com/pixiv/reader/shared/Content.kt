package com.pixiv.reader.shared

import com.pixiv.reader.core.data.UserBlocks
import com.pixiv.reader.core.common.config.MangaContentType
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import kotlinx.coroutines.flow.MutableStateFlow
import com.pixiv.reader.core.network.comic.ComicSource
import com.pixiv.reader.core.network.fanbox.FanboxSource

data class Trend(val term: String, val label: String)

val Query.artworkType: MangaContentType get() = when {
    feed == Feed.MANGA -> MangaContentType.MANGA
    contentType == "ugoira" -> MangaContentType.UGOIRA
    else -> MangaContentType.ILLUST
}

data class Comment(val id: Long, val author: Creator, val text: String, val date: String, val replies: Boolean, val stamp: String?,
    val replyTo: String? = null)
data class Sticker(val id: Long, val url: String)
data class Chapter(val id: Long, val title: String, val order: Int, val wordCount: Int = 0)
class SearchImage(val name: String, val jpeg: ByteArray)
typealias SourceResults = com.pixiv.reader.core.network.search.SourceResults
typealias SourceSearchException = com.pixiv.reader.core.network.search.SourceSearchException

interface Catalog : RelationSource, UserBlocks, CommentSource<Comment, Sticker> {
    suspend fun fetch(query: Query, cursor: String? = null): Page<Work>
    suspend fun detail(work: Work): Work
    val premium: Boolean
    val translations: Translations
    val comics: ComicSource
    val fanbox: FanboxSource
    suspend fun trending(): List<Trend>
    suspend fun suggestions(word: String): List<String>
    suspend fun searchOptions(): SearchOptions
    suspend fun bookmarkTags(novel: Boolean, privateOnly: Boolean): List<String>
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
