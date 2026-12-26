package com.pixiv.reader.shared

import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.NovelCardData
import com.pixiv.reader.core.network.model.InboxItem

data class MutedHistory(val users: List<AuthorInfo?> = emptyList(), val tags: List<String> = emptyList())

enum class Kind { ILLUST, MANGA, UGOIRA, NOVEL, USER, SERIES, ARTICLE, COMIC, FANBOX }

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

fun Work.novelCard() = NovelCardData(
    id = id, title = title, coverUrl = cardCover ?: cover,
    authorId = creator.id, authorName = creator.name, authorAvatarUrl = creator.avatar,
    publishDate = date, seriesTitle = seriesTitle, seriesId = seriesId,
    favoriteCount = favorites, wordCount = wordCount,
    tags = cardTags ?: tags.take(6), isFavorite = bookmarked,
    serverMuted = muted, isR18 = adult, isAi = ai,
)
