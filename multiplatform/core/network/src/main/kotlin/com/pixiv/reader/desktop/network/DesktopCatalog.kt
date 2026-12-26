package com.pixiv.reader.desktop.network

import com.pixiv.reader.core.network.model.seriesWork
import com.pixiv.reader.core.data.profileWork
import com.pixiv.reader.core.network.feed.userEntries
import com.pixiv.reader.core.network.model.watchWork
import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.network.model.creator
import com.pixiv.reader.core.network.model.plainText
import com.pixiv.reader.core.network.model.creatorWork
import com.pixiv.reader.core.network.feed.workComments
import com.pixiv.reader.core.network.feed.publishComment
import com.pixiv.api.Pageable
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.network.favorite.bookmarkTagNames
import com.pixiv.reader.core.network.favorite.changeBookmark
import com.pixiv.reader.core.network.favorite.changeFollow
import com.pixiv.reader.core.network.favorite.changeWatch
import com.pixiv.reader.core.network.favorite.draft
import com.pixiv.reader.core.network.favorite.readBookmark
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.network.ugoira.animationFrames
import com.pixiv.reader.core.network.ugoira.archiveUrl
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.network.feed.mangaSeriesPage
import com.pixiv.reader.core.network.feed.novelSeriesPage
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.core.data.toDetailInfo
import com.pixiv.reader.core.data.authorInfo
import com.pixiv.reader.core.data.submitUserBlock
import com.pixiv.reader.core.network.feed.HomeFeed
import com.pixiv.reader.core.network.feed.articlePage
import com.pixiv.reader.core.network.feed.artworkDetail
import com.pixiv.reader.core.network.feed.artworkPage
import com.pixiv.reader.core.network.feed.artworkRanking
import com.pixiv.reader.core.network.feed.creatorRanking
import com.pixiv.reader.core.network.feed.homePage
import com.pixiv.reader.core.network.feed.homeTags
import com.pixiv.reader.core.network.feed.novelDetail
import com.pixiv.reader.core.network.feed.novelPage
import com.pixiv.reader.core.network.feed.pageAddress
import com.pixiv.reader.core.network.feed.relatedArtwork
import com.pixiv.reader.core.network.feed.novelRanking
import com.pixiv.reader.core.network.feed.userProfile
import com.pixiv.reader.core.network.feed.watchPage
import com.pixiv.reader.core.network.feed.notificationPage
import com.pixiv.reader.core.network.comic.ComicSource
import com.pixiv.reader.core.network.fanbox.FanboxSource
import com.pixiv.reader.core.network.novel.findNovelMarkerPage
import com.pixiv.reader.core.network.search.fetchIllustPage
import com.pixiv.reader.core.network.search.searchChoices
import com.pixiv.reader.core.network.search.fetchNovelPage
import com.pixiv.reader.core.network.search.fetchUserPage
import com.pixiv.reader.core.network.search.suggestTagNames
import com.pixiv.reader.core.network.session.webSessionToken
import com.pixiv.reader.shared.*
import kotlinx.coroutines.flow.MutableStateFlow

/** App API 的下一页会自动附带当前会话，连同本地快照恢复的游标一起校验。 */
internal fun trustedCursor(value: String, host: String = "app-api.pixiv.net"): String {
    pageAddress(value, host)
    return value
}

private fun <T : Any> Pageable<T>.page(mapper: (T) -> Work?): Page<Work> {
    val rows: List<T?> = items.orEmpty()
    return Page(rows.mapNotNull { it?.let(mapper)?.takeIf { work -> work.id > 0 } }, nextPageUrl?.takeIf(String::isNotBlank))
}

private fun Pageable<Illust>.images() = page { it.work() }
private fun Pageable<Novel>.books() = page { it.work() }
private fun Pageable<UserPreview>.people() = page { it.creatorWork() }

internal class DesktopCatalog(private val connection: () -> DesktopConnection) : Catalog {
    private val DesktopConnection.api get() = clients.appApi

    private suspend fun <T> request(block: suspend DesktopConnection.() -> T): T {
        val active = connection()
        return active.request { active.block() }
    }

    override suspend fun fillSeries(
        target: MutableStateFlow<Map<Long, SeriesDetailInfo>>,
        ids: List<Long>,
        novels: Boolean,
    ) {
        val active = connection()
        if (!active.isCurrent()) return
        active.seriesCaches.fill(ids, target, novels) { id ->
            active.request {
                if (novels) active.api.novelSeriesPage(id).toDetailInfo() else active.api.mangaSeriesPage(id).toDetailInfo()
            }
        }
    }

    override suspend fun sourceThumbnail(url: String) = request { search.thumbnail(url) }

    override suspend fun findSources(image: SearchImage, key: String) = request { search.find(image, key) }

    override suspend fun fetch(query: Query, cursor: String?) = request {
        when (query.feed) {
            Feed.LATER, Feed.HISTORY -> error("Use Library.list")
            else -> remote(query, cursor?.let { trustedCursor(it) })
        }
    }

    private suspend fun DesktopConnection.remote(q: Query, next: String?): Page<Work> {
        suspend fun userList(list: UserList): Page<Work> {
            val own = list == UserList.BOOKMARKS || list == UserList.BOOKMARK_NOVELS || list == UserList.FOLLOWING
            val target = if (q.id == 0L && own) uid else q.id
            val request = UserListRequest(list, target, uid, q.privateOnly, q.text)
            val page = api.userEntries(request, next) { work, _ -> work }
            return Page(page.rows.orEmpty().filterNotNull(), page.cursor)
        }
        return when (q.feed) {
            Feed.HOME, Feed.MANGA -> api.artworkPage(q.artworkType, next).images()
            Feed.NOVELS -> api.novelPage(NovelChannel.RECOMMEND, next).books()
            Feed.FOLLOWING -> api.homePage(HomeFeed.FOLLOW, next).images()
            Feed.NOVEL_FOLLOWING -> api.novelPage(NovelChannel.FOLLOW, next, includePrivate = q.target.isEmpty()).books()
            Feed.FOLLOWING_USERS -> userList(UserList.FOLLOWING)
            Feed.BOOKMARK_USERS -> userList(UserList.BOOKMARK_USERS)
            Feed.RELATED_USERS -> userList(UserList.RELATED)
            Feed.USER_RANK -> api.creatorRanking(q.rankingQuery(), next).people()
            Feed.AI_RANK, Feed.ERA_RANK, Feed.WALLPAPER_RANK,
            Feed.ILLUST_RANK, Feed.MANGA_RANK -> api.artworkRanking(q.rankingQuery(), next).let {
                rankedWorks(it.items, it.nextPageUrl, Illust::work)
            }
            Feed.NOVEL_RANK -> api.novelRanking(q.rankingQuery(), next).let {
                rankedWorks(it.items, it.nextPageUrl, Novel::work)
            }
            Feed.SEARCH -> api.fetchIllustPage(requireNotNull(q.request), next).images()
            Feed.SEARCH_NOVELS -> api.fetchNovelPage(requireNotNull(q.request), next).books()
            Feed.SEARCH_USERS -> api.fetchUserPage(q.text, next).people()
            Feed.BOOKMARKS -> userList(UserList.BOOKMARKS)
            Feed.BOOKMARK_NOVELS -> userList(UserList.BOOKMARK_NOVELS)
            Feed.USER_WORKS -> {
                val list = if (q.contentType == "manga") UserList.MANGA else UserList.ILLUSTRATIONS
                userList(list)
            }
            Feed.USER_NOVELS -> userList(UserList.NOVELS)
            Feed.RELATED -> api.relatedArtwork(q.id, next).images()
            Feed.SERIES -> api.novelSeriesPage(q.id, next).let {
                if (next == null) seriesCaches.novelCache.put(q.id, it.toDetailInfo())
                val info = it.novel_series_detail
                it.books().copy(watched = info?.watchlist_added, series = info?.seriesWork(q.id, novel = true))
            }
            Feed.MANGA_SERIES -> api.mangaSeriesPage(q.id, next).let {
                val info = it.illust_series_detail
                if (next == null) seriesCaches.mangaCache.put(q.id, it.toDetailInfo())
                it.images().copy(watched = info?.watchlist_added, series = info?.seriesWork(q.id, novel = false))
            }
            Feed.USER_NOVEL_SERIES -> userList(UserList.NOVEL_SERIES)
            Feed.USER_MANGA_SERIES -> userList(UserList.MANGA_SERIES)
            Feed.WATCH_NOVELS, Feed.WATCH_MANGA -> {
                val novels = q.feed == Feed.WATCH_NOVELS
                val result = api.watchPage(novels, next)
                result.page { if (it.isMasked) null else it.watchWork(novels) }
            }
            Feed.ARTICLES -> api.articlePage(next).page {
                Work(it.id, Kind.ARTICLE, it.title.orEmpty(), Creator(0, "pixivision"),
                    it.thumbnail, date = it.published.orEmpty(), link = it.link,
                    tags = listOfNotNull(it.category))
            }
            Feed.NOTIFICATIONS -> api.notificationPage(uid > 0, q.id.takeUnless { it == 0L }, next).page {
                Work(it.id, Kind.ARTICLE, it.text.plainText(), Creator(0, "pixiv"),
                    it.cover ?: it.avatar, date = it.createdAt.orEmpty(),
                    link = it.target, notificationId = it.id, notice = it)
            }
            else -> error("Unsupported source")
        }
    }

    override suspend fun detail(work: Work) = request {
        when {
            work.isNovel -> requireNotNull(api.novelDetail(work.id)).let { it.work().copy(captionHtml = it.caption) }
            work.isImage -> requireNotNull(api.artworkDetail(work.id)).let { it.work().copy(captionHtml = it.caption) }
            work.kind == Kind.USER -> api.userProfile(work.id).profileWork() ?: throw NoSuchElementException()
            else -> work
        }
    }

    override val premium get() = connection().premium
    override val translations: Translations get() = connection().translations
    override val comics: ComicSource get() = connection().comics.comic
    override val fanbox: FanboxSource get() = connection().fanbox.fanbox

    override suspend fun trending() = request { api.homeTags() }.map {
        val term = it.tag.orEmpty()
        Trend(term, it.translated_name ?: term)
    }

    override suspend fun suggestions(word: String) = request { api.suggestTagNames(word) }

    override suspend fun searchOptions() = request { api.searchChoices() }

    override suspend fun bookmarkDetails(work: Work): BookmarkDetails = request {
        val detail = requireNotNull(api.readBookmark(work.id, work.isNovel))
        val draft = detail.draft()
        BookmarkDetails(draft.privateOnly, draft.tags, detail.is_bookmarked)
    }

    override suspend fun bookmarkTags(novel: Boolean, privateOnly: Boolean) =
        request { api.bookmarkTagNames(uid, novel, privateOnly) }

    override suspend fun bookmark(work: Work, value: Boolean, privateOnly: Boolean, tags: List<String>) = request {
        require(work.isImage || work.isNovel)
        api.changeBookmark(work.id, work.isNovel, value, BookmarkDraft(privateOnly, tags))
    }

    override suspend fun follow(id: Long, value: Boolean, privateOnly: Boolean) =
        request { api.changeFollow(id, value, privateOnly) }

    override suspend fun mutedHistory(): MutedHistory {
        val rows = request { api.getMutedHistory() }
        return MutedHistory(
            rows.mute_users.orEmpty().map { it.user?.authorInfo() },
            rows.mute_tags.orEmpty().map { it.translated_name ?: it.tag_name.orEmpty() },
        )
    }

    override suspend fun isUserBlocked(id: Long): Boolean? = request {
        web.request {
            if (webSessionToken(cookie).isNullOrBlank()) null
            else api.getWebUserDetail(id).takeIf { it.error == false }?.body?.isBlocking
        }
    }

    override suspend fun changeUserBlock(id: Long, blocked: Boolean): Unit = request {
        web.request {
            submitUserBlock(webSessionToken(cookie), id, blocked, api::saveBlock).getOrThrow()
        }
    }

    override suspend fun marker(novelId: Long) = request {
        findNovelMarkerPage(novelId) { cursor -> api.getNovelMarkers(cursor) }
    }

    override suspend fun mark(novelId: Long, page: Int?): Unit = request {
        require(novelId > 0 && (page == null || page > 0))
        if (page == null) api.removeNovelMarker(novelId) else api.addNovelMarker(novelId, page)
    }

    override suspend fun watch(seriesId: Long, novel: Boolean, add: Boolean) =
        request { api.changeWatch(seriesId, novel, add) }

    override suspend fun comments(work: Work, cursor: String?, parentId: Long?): Page<Comment> = request {
        val data = api.workComments(work.isNovel, work.id, cursor?.let { trustedCursor(it) }, parentId)
        Page(data.comments.orEmpty().map {
            Comment(it.id, it.user.creator(), it.comment.orEmpty(), it.date.orEmpty(), it.has_replies, it.stamp?.stamp_url,
                it.parent_comment?.user?.name)
        }, data.next_url)
    }

    override suspend fun stickers() = request { api.getStamps() }.stamps.mapNotNull { item ->
        item.stamp_url?.takeIf { it.isNotBlank() && item.stamp_id > 0 }?.let { Sticker(item.stamp_id, it) }
    }

    override suspend fun post(work: Work, text: String, parentId: Long?, stamp: Long?): Unit = request {
        require(work.isImage || work.isNovel)
        api.publishComment(work.isNovel, work.id, text, parentId, stamp)
    }

    override suspend fun deleteComment(commentId: Long, novel: Boolean): Unit = request {
        api.deleteComment(if (novel) "novel" else "illust", commentId)
    }

    override suspend fun animation(id: Long): AnimationInfo {
        val meta = requireNotNull(request { api.getUgoiraMetadata(id) }.ugoira_metadata)
        val zip = requireNotNull(meta.archiveUrl(highQuality = true))
        return AnimationInfo(zip, meta.frames.orEmpty().animationFrames())
    }
}
