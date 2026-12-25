package com.pixiv.reader.shared

import com.pixiv.reader.core.common.config.MangaContentType
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.RankingBoard
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import kotlinx.coroutines.flow.MutableStateFlow
import com.pixiv.reader.core.network.comic.ComicSource
import com.pixiv.reader.core.network.fanbox.FanboxSource
import com.pixiv.reader.core.network.model.InboxItem
import com.pixiv.reader.feature.discover.state.SearchFilters
import com.pixiv.reader.feature.discover.state.SearchRequest
import com.pixiv.reader.feature.discover.state.SearchType

enum class Kind { ILLUST, MANGA, UGOIRA, NOVEL, USER, SERIES, ARTICLE, COMIC, FANBOX }
enum class Feed {
    HOME, FOLLOWING, MANGA, NOVELS, NOVEL_FOLLOWING, FOLLOWING_USERS, ALL_FOLLOWING,
    ILLUST_RANK, MANGA_RANK, NOVEL_RANK, USER_RANK, AI_RANK, ERA_RANK, WALLPAPER_RANK,
    SEARCH, SEARCH_NOVELS, SEARCH_USERS,
    BOOKMARKS, BOOKMARK_NOVELS, USER_WORKS, USER_NOVELS, RELATED_USERS, BOOKMARK_USERS, RELATED, SERIES, MANGA_SERIES,
    USER_NOVEL_SERIES, USER_MANGA_SERIES, WATCH_NOVELS, WATCH_MANGA, HISTORY, LATER, NOTIFICATIONS, ARTICLES, COMIC, FANBOX
}

val SearchType.feed: Feed get() = when (this) {
    SearchType.ILLUST -> Feed.SEARCH
    SearchType.NOVEL -> Feed.SEARCH_NOVELS
    SearchType.USER -> Feed.SEARCH_USERS
}

fun Feed.searchTypeOrNull(): SearchType? = SearchType.entries.firstOrNull { it.feed == this }

private val boards = mapOf(
    Feed.ILLUST_RANK to RankingBoard.ILLUST,
    Feed.MANGA_RANK to RankingBoard.MANGA,
    Feed.NOVEL_RANK to RankingBoard.NOVEL,
    Feed.AI_RANK to RankingBoard.AI,
    Feed.ERA_RANK to RankingBoard.ERA,
    Feed.WALLPAPER_RANK to RankingBoard.WALLPAPER,
    Feed.USER_RANK to RankingBoard.USERS,
)

val rankingFeeds = boards.keys - Feed.USER_RANK
fun Query.rankingQuery() = boards.getValue(feed).request(sort, date)

data class MutedHistory(val users: List<AuthorInfo?> = emptyList(), val tags: List<String> = emptyList())

data class BookmarkDetails(val privateOnly: Boolean, val tags: List<String>, val bookmarked: Boolean = true)

data class Trend(val term: String, val label: String)
data class SearchOptions(
    val tools: List<String> = emptyList(),
    val genres: List<SearchGenreOption> = emptyList(),
    val languages: List<SearchLangOption> = emptyList(),
)

data class Query(
    val feed: Feed,
    val text: String = "",
    val id: Long = 0,
    val sort: String = "",
    val target: String = "",
    val startDate: String = "",
    val minBookmarks: Int = 0,
    val contentType: String = "",
    val filters: SearchFilters? = null,
    val request: SearchRequest? = null,
    val privateOnly: Boolean = false,
    val date: String = "",
)

val Query.artworkType: MangaContentType get() = when {
    feed == Feed.MANGA -> MangaContentType.MANGA
    contentType == "ugoira" -> MangaContentType.UGOIRA
    else -> MangaContentType.ILLUST
}

data class Creator(
    val id: Long,
    val name: String,
    val avatar: String? = null,
    val followed: Boolean = false,
    val about: String = "",
)

data class Work(
    val id: Long,
    val kind: Kind,
    val title: String,
    val creator: Creator,
    val cover: String? = null,
    val width: Int = 0,
    val height: Int = 0,
    val caption: String = "",
    val tags: List<String> = emptyList(),
    val date: String = "",
    val pages: List<String> = emptyList(),
    val originals: List<String> = emptyList(),
    val pageCount: Int = 1,
    val wordCount: Int = 0,
    val favorites: Int = 0,
    val views: Int = 0,
    val bookmarked: Boolean = false,
    val seriesId: Long? = null,
    val seriesTitle: String? = null,
    val novelSeries: Boolean = false,
    val adult: Boolean = false,
    val ai: Boolean = false,
    val muted: Boolean = false,
    val link: String? = null,
    val notificationId: Long? = null,
    val cardTags: List<String>? = null,
    val cardCover: String? = null,
    val language: String? = null,
    val previews: List<Work>? = null,
    val concluded: Boolean? = null,
    val authorInfo: AuthorInfo? = null,
    val captionHtml: String? = null,
    val latestId: Long? = null,
    val notice: InboxItem? = null,
) {
    val key: String get() = notificationId?.let { "notification:$it" }
        ?: if (kind == Kind.SERIES && novelSeries) "novel-series:$id" else "$kind:$id"
    val blockKey: String get() = (if (isNovel) "novel:" else "illust:") + id
    val isNovel get() = kind == Kind.NOVEL
    val isImage get() = kind == Kind.ILLUST || kind == Kind.MANGA || kind == Kind.UGOIRA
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

sealed interface Destination {
    data class Detail(val work: Work) : Destination
    data class Listing(val query: Query) : Destination
    data class Viewer(val work: Work, val page: Int = 0, val downloaded: Download? = null) : Destination
    data class Reader(val id: Long, val source: String = "", val title: String = "", val toEnd: Boolean = false) : Destination
    data object Downloads : Destination
    data object ReverseSearch : Destination
    data class Settings(val section: String = "") : Destination
    data object AddAccount : Destination
    data object Disclaimer : Destination
}
