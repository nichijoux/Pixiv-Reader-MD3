package com.pixiv.reader.shared

import com.pixiv.reader.core.common.config.MangaContentType
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import kotlinx.coroutines.flow.MutableStateFlow
import com.pixiv.reader.core.network.comic.ComicSource
import com.pixiv.reader.core.network.fanbox.FanboxSource

data class BookmarkDetails(val privateOnly: Boolean, val tags: List<String>, val bookmarked: Boolean = true)

data class Trend(val term: String, val label: String)

val Query.artworkType: MangaContentType get() = when {
    feed == Feed.MANGA -> MangaContentType.MANGA
    contentType == "ugoira" -> MangaContentType.UGOIRA
    else -> MangaContentType.ILLUST
}

data class Page<T>(
    val items: List<T>,
    val cursor: String? = null,
    val watched: Boolean? = null,
    val series: Work? = null,
    // 仅畸形榜页需在投影与分页之间保留空位，不写入旧版首屏快照。
    @kotlin.jvm.Transient val rankSlots: List<T?>? = null,
)

fun <T : Any> rankedWorks(rows: List<T?>?, cursor: String?, project: (T) -> Work): Page<Work> {
    val slots = rows.orEmpty().map { it?.let(project)?.takeIf { work -> work.id > 0L } }
    val items = slots.filterNotNull()
    return Page(items, cursor?.takeIf(String::isNotBlank), rankSlots = slots.takeIf { it.size != items.size })
}

data class Comment(val id: Long, val author: Creator, val text: String, val date: String, val replies: Boolean, val stamp: String?,
    val replyTo: String? = null)
data class Sticker(val id: Long, val url: String)
data class Chapter(val id: Long, val title: String, val order: Int, val wordCount: Int = 0)
typealias AnimationFrame = com.pixiv.reader.core.common.media.AnimationFrame
data class AnimationInfo(val zip: String, val frames: List<AnimationFrame>)
class SearchImage(val name: String, val jpeg: ByteArray)
typealias SourceResults = com.pixiv.reader.core.network.search.SourceResults
typealias SourceSearchException = com.pixiv.reader.core.network.search.SourceSearchException

interface Catalog {
    suspend fun fetch(query: Query, cursor: String? = null): Page<Work>
    suspend fun detail(work: Work): Work
    val premium: Boolean
    val translations: Translations
    val comics: ComicSource
    val fanbox: FanboxSource
    suspend fun trending(): List<Trend>
    suspend fun suggestions(word: String): List<String>
    suspend fun searchOptions(): SearchOptions
    suspend fun bookmarkDetails(work: Work): BookmarkDetails
    suspend fun bookmarkTags(novel: Boolean, privateOnly: Boolean): List<String>
    suspend fun bookmark(work: Work, value: Boolean, privateOnly: Boolean = false, tags: List<String> = emptyList())
    suspend fun follow(id: Long, value: Boolean, privateOnly: Boolean = false)
    suspend fun mutedHistory(): MutedHistory
    suspend fun isUserBlocked(id: Long): Boolean?
    suspend fun changeUserBlock(id: Long, blocked: Boolean)
    suspend fun fillSeries(
        target: MutableStateFlow<Map<Long, SeriesDetailInfo>>,
        ids: List<Long>,
        novels: Boolean,
    )
    suspend fun watch(seriesId: Long, novel: Boolean, add: Boolean)
    suspend fun marker(novelId: Long): Int?
    suspend fun mark(novelId: Long, page: Int?)
    suspend fun comments(work: Work, cursor: String? = null, parentId: Long? = null): Page<Comment>
    suspend fun stickers(): List<Sticker>
    suspend fun post(work: Work, text: String, parentId: Long?, stamp: Long? = null)
    suspend fun deleteComment(commentId: Long, novel: Boolean)
    suspend fun animation(id: Long): AnimationInfo
    suspend fun sourceThumbnail(url: String): ByteArray
    suspend fun findSources(image: SearchImage, key: String): SourceResults
}
