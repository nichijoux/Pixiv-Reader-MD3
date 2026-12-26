package com.pixiv.reader.shared

import com.pixiv.reader.core.common.config.matchesBlock
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.matchesNovel
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.NovelCardData

fun bookmarkWork(id: Long, novel: Boolean) = Work(id, if (novel) Kind.NOVEL else Kind.ILLUST, "", Creator(0, ""))

data class BookmarkDetails(val privateOnly: Boolean, val tags: List<String>, val bookmarked: Boolean = true)

interface RelationSource {
    suspend fun bookmarkDetails(work: Work): BookmarkDetails
    suspend fun bookmark(work: Work, value: Boolean, privateOnly: Boolean = false, tags: List<String> = emptyList())
    suspend fun follow(id: Long, value: Boolean, privateOnly: Boolean = false)
    suspend fun watch(seriesId: Long, novel: Boolean, add: Boolean)
}

data class MutedHistory(val users: List<AuthorInfo?> = emptyList(), val tags: List<String> = emptyList())

enum class Kind { ILLUST, MANGA, UGOIRA, NOVEL, USER, SERIES, ARTICLE, COMIC, FANBOX }

data class Creator(
    val id: Long,
    val name: String,
    val avatar: String? = null,
    val followed: Boolean = false,
    val about: String = "",
)

// 列表按同一份作品读取身份、筛选字段和收藏初值。原始载荷仍可用于快照、横滑和下载。
interface WorkEntry {
    val work: Work
    val confirmedBookmark: Boolean? get() = work.bookmarked
}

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
) : WorkEntry {
    override val work: Work get() = this
    val key: String get() = notificationId?.let { "notification:$it" }
        ?: if (kind == Kind.SERIES && novelSeries) "novel-series:$id" else "$kind:$id"
    val targetType: String get() = if (isNovel) "novel" else "illust"
    val blockKey: String get() = "$targetType:$id"
    val isNovel get() = kind == Kind.NOVEL
    val isImage get() = kind == Kind.ILLUST || kind == Kind.MANGA || kind == Kind.UGOIRA
}

// 频道保留可手动揭开的屏蔽作品，作者预览、详情和横滑窗口则必须排除它们。
fun FeedFilter.allows(work: Work): Boolean =
    content.acceptsWork(work.adult, work.ai) &&
        !matchesBlock(
            work.muted, work.blockKey.takeIf { work.isImage || work.isNovel }, work.creator.id, work.tags,
            blockedWorks, blockedUsers, mutedTags, normalized = true,
        ) { it }

fun FeedFilter.accepts(query: Query, work: Work): Boolean =
    accepts(work.adult, work.ai, work.muted, work.creator.id, work.tags) { it } &&
        (query.feed != Feed.HOME || query.contentType.isBlank() || query.contentType == work.kind.name.lowercase()) &&
        (query.feed != Feed.NOVELS || language.matchesNovel(work.language, work.title, work.caption))

fun NovelCardData.cardWork(
    creator: Creator = Creator(authorId, authorName.orEmpty(), authorAvatarUrl),
    image: String? = coverUrl,
    description: String = "",
    detailTags: List<String> = tags.orEmpty(),
    pages: Int = 1,
    views: Int = 0,
    hidden: Boolean = false,
    language: String? = null,
) = Work(
    id, Kind.NOVEL, title.orEmpty(), creator, image,
    caption = description, tags = detailTags, date = publishDate.orEmpty(), pageCount = pages,
    wordCount = wordCount, favorites = favoriteCount, views = views,
    bookmarked = isFavorite, seriesId = seriesId, seriesTitle = seriesTitle,
    adult = isR18, ai = isAi, muted = serverMuted || hidden,
    link = "https://www.pixiv.net/novel/show.php?id=$id",
    cardTags = tags.orEmpty(), cardCover = coverUrl, language = language,
)

fun Work.novelCard() = NovelCardData(
    id = id, title = title, coverUrl = cardCover ?: cover,
    authorId = creator.id, authorName = creator.name, authorAvatarUrl = creator.avatar,
    publishDate = date, seriesTitle = seriesTitle, seriesId = seriesId,
    favoriteCount = favorites, wordCount = wordCount,
    tags = cardTags ?: tags.take(6), isFavorite = bookmarked,
    serverMuted = muted, isR18 = adult, isAi = ai,
)

interface CommentSource<C : Any, S : Any> {
    suspend fun comments(work: Work, cursor: String? = null, parentId: Long? = null): Page<C>
    suspend fun stickers(): List<S>
    suspend fun post(work: Work, text: String, parentId: Long?, stamp: Long? = null)
    suspend fun deleteComment(commentId: Long, novel: Boolean)
}
