package com.pixiv.reader.desktop.network

import com.pixiv.api.Pageable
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
import com.pixiv.reader.core.common.model.previewIllusts
import com.pixiv.reader.core.common.model.squareCover
import com.pixiv.reader.core.data.SeriesDetailLoader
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
import com.pixiv.reader.core.network.feed.userArtwork
import com.pixiv.reader.core.network.feed.userBooks
import com.pixiv.reader.core.network.feed.userPeople
import com.pixiv.reader.core.network.feed.userProfile
import com.pixiv.reader.core.network.feed.userNovelSeries
import com.pixiv.reader.core.network.feed.userMangaSeries
import com.pixiv.reader.core.network.feed.watchPage
import com.pixiv.reader.core.network.feed.notificationPage
import com.pixiv.reader.core.network.comic.ComicSource
import com.pixiv.reader.core.network.fanbox.FanboxSource
import com.pixiv.reader.core.network.novel.findNovelMarkerPage
import com.pixiv.reader.core.network.search.fetchIllustPage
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
private fun Pageable<UserPreview>.people() = page { p ->
    p.user?.work()?.copy(
        muted = p.is_muted == true,
        date = p.illusts.orEmpty().firstOrNull()?.create_date.orEmpty(),
        previews = p.previewIllusts().map { item ->
            item.work().copy(cardCover = item.image_urls?.squareCover())
        },
    )
}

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
        val cache = if (novels) active.novelSeries else active.mangaSeries
        SeriesDetailLoader(cache).backfillInfos(target, ids, concurrency = 4) { id ->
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
        fun userList(list: UserList): UserListRequest {
            val own = list == UserList.BOOKMARKS || list == UserList.BOOKMARK_NOVELS || list == UserList.FOLLOWING
            val target = if (q.id == 0L && own) uid else q.id
            return UserListRequest(list, target, uid, q.privateOnly, q.text)
        }
        return when (q.feed) {
            Feed.HOME, Feed.MANGA -> api.artworkPage(q.artworkType, next).images()
            Feed.NOVELS -> api.novelPage(NovelChannel.RECOMMEND, next).books()
            Feed.FOLLOWING -> api.homePage(HomeFeed.FOLLOW, next).images()
            Feed.NOVEL_FOLLOWING -> api.novelPage(NovelChannel.FOLLOW, next, includePrivate = q.target.isEmpty()).books()
            Feed.FOLLOWING_USERS -> api.userPeople(userList(UserList.FOLLOWING), next).people()
            Feed.BOOKMARK_USERS -> api.userPeople(userList(UserList.BOOKMARK_USERS), next).people()
            Feed.RELATED_USERS -> api.userPeople(userList(UserList.RELATED), next).people()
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
            Feed.BOOKMARKS -> api.userArtwork(userList(UserList.BOOKMARKS), next).images()
            Feed.BOOKMARK_NOVELS -> api.userBooks(userList(UserList.BOOKMARK_NOVELS), next).books()
            Feed.USER_WORKS -> {
                val list = if (q.contentType == "manga") UserList.MANGA else UserList.ILLUSTRATIONS
                api.userArtwork(userList(list), next).images()
            }
            Feed.USER_NOVELS -> api.userBooks(userList(UserList.NOVELS), next).books()
            Feed.RELATED -> api.relatedArtwork(q.id, next).images()
            Feed.SERIES -> api.novelSeriesPage(q.id, next).let {
                if (next == null) novelSeries.put(q.id, it.toDetailInfo())
                val info = it.novel_series_detail
                it.books().copy(watched = info?.watchlist_added, series = info?.let { detail ->
                    Work(q.id, Kind.SERIES, detail.title.orEmpty(), detail.user.creator(),
                        caption = (detail.caption?.takeIf(String::isNotBlank) ?: detail.display_text).plainText(),
                        pageCount = detail.content_count, novelSeries = true, wordCount = detail.total_character_count,
                        concluded = detail.is_concluded, bookmarked = detail.watchlist_added == true)
                })
            }
            Feed.MANGA_SERIES -> api.mangaSeriesPage(q.id, next).let {
                val info = it.illust_series_detail
                if (next == null) mangaSeries.put(q.id, it.toDetailInfo())
                it.images().copy(watched = info?.watchlist_added, series = info?.let { detail ->
                    Work(q.id, Kind.SERIES, detail.title.orEmpty(), detail.user.creator(),
                        caption = detail.caption.plainText(), captionHtml = detail.caption,
                        pageCount = detail.series_work_count, bookmarked = detail.watchlist_added == true)
                })
            }
            Feed.USER_NOVEL_SERIES -> api.userNovelSeries(userList(UserList.NOVEL_SERIES), next).page {
                Work(it.id, Kind.SERIES, it.title.orEmpty(), it.user.creator(), caption = it.caption.plainText(),
                    pageCount = it.content_count, novelSeries = true, wordCount = it.total_character_count,
                    concluded = it.is_concluded, bookmarked = it.watchlist_added)
            }
            Feed.USER_MANGA_SERIES -> api.userMangaSeries(userList(UserList.MANGA_SERIES), next).page {
                Work(it.id, Kind.SERIES, it.title.orEmpty(), it.user.creator(), it.cover_image_urls?.best(),
                    caption = it.caption.plainText(), pageCount = it.series_work_count, date = it.create_date.orEmpty())
            }
            Feed.WATCH_NOVELS, Feed.WATCH_MANGA -> {
                val novels = q.feed == Feed.WATCH_NOVELS
                val result = api.watchPage(novels, next)
                result.page {
                    if (it.isMasked) null else Work(it.id, Kind.SERIES, it.title.orEmpty(), it.user.creator(),
                        date = it.last_published_content_datetime.orEmpty(), link = it.url,
                        pageCount = it.published_content_count, novelSeries = novels, bookmarked = true,
                        latestId = it.latest_content_id)
                }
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
            work.kind == Kind.USER -> api.userProfile(work.id).let { detail ->
                val user = requireNotNull(detail.user)
                user.work().copy(authorInfo = user.authorInfo(detail.profile))
            }
            else -> work
        }
    }

    override val premium get() = connection().premium
    override val translations: Translations get() = connection().translations
    override val comics: ComicSource get() = connection().comics
    override val fanbox: FanboxSource get() = connection().fanbox

    override suspend fun trending() = request { api.homeTags() }.map {
        val term = it.tag.orEmpty()
        Trend(term, it.translated_name ?: term)
    }

    override suspend fun suggestions(word: String) = request { api.suggestTagNames(word) }

    override suspend fun searchOptions(): SearchOptions {
        val data = request { api.searchOptions(word = "") }
        return SearchOptions(
            tools = data.illust?.tool?.options.orEmpty(),
            genres = data.novel?.genre?.options.orEmpty().map { SearchGenreOption(it.id, it.label) },
            languages = data.novel?.lang?.options.orEmpty().map { SearchLangOption(it.code, it.name) },
        )
    }

    override suspend fun bookmarkDetails(work: Work): BookmarkDetails {
        val result = request {
            if (work.isNovel) api.getNovelBookmarkDetail(work.id) else api.getIllustBookmarkDetail(work.id)
        }
        val detail = requireNotNull(result.bookmark_detail)
        return BookmarkDetails(detail.restrict == "private", detail.tags.mapNotNull { it.name }, detail.is_bookmarked)
    }

    override suspend fun bookmarkTags(novel: Boolean, privateOnly: Boolean): List<String> {
        val restrict = if (privateOnly) "private" else "public"
        val result = request {
            if (novel) api.getNovelBookmarkTags(uid, restrict) else api.getIllustBookmarkTags(uid, restrict)
        }
        return result.tags.mapNotNull { it.name }
    }

    override suspend fun bookmark(work: Work, value: Boolean, privateOnly: Boolean, tags: List<String>): Unit = request {
        require(work.isImage || work.isNovel)
        val restrict = if (privateOnly) "private" else "public"
        if (work.isNovel) {
            if (value) api.bookmarkNovel(work.id, restrict, tags) else api.unbookmarkNovel(work.id)
        } else {
            if (value) api.bookmarkIllust(work.id, restrict, tags) else api.unbookmarkIllust(work.id)
        }
    }

    override suspend fun follow(id: Long, value: Boolean, privateOnly: Boolean): Unit = request {
        if (value) api.followUser(id, if (privateOnly) "private" else "public") else api.unfollowUser(id)
    }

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

    override suspend fun watch(seriesId: Long, novel: Boolean, add: Boolean): Unit = request {
        if (novel) {
            if (add) api.addWatchlistNovel(seriesId) else api.removeWatchlistNovel(seriesId)
        } else {
            if (add) api.addWatchlistManga(seriesId) else api.removeWatchlistManga(seriesId)
        }
    }

    override suspend fun comments(work: Work, cursor: String?, parentId: Long?): Page<Comment> = request {
        val data = when {
            cursor != null -> api.getNextComments(trustedCursor(cursor))
            parentId != null -> api.getCommentReplies(if (work.isNovel) "novel" else "illust", parentId)
            work.isNovel -> api.getNovelComments(work.id)
            else -> api.getIllustComments(work.id)
        }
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
        require(if (stamp == null) text.isNotBlank() else stamp > 0 && text.isEmpty())
        if (work.isNovel) api.postNovelComment(work.id, text, parentId, stamp)
        else api.postIllustComment(work.id, text, parentId, stamp)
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
