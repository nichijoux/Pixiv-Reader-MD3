package com.pixiv.reader.desktop.network

import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.data.SeriesDetailCache
import com.pixiv.reader.core.data.SeriesDetailLoader
import com.pixiv.reader.core.data.toDetailInfo
import com.pixiv.reader.core.data.authorInfo
import com.pixiv.reader.core.data.submitUserBlock
import com.pixiv.reader.core.network.model.toInboxItem
import com.pixiv.reader.core.network.novel.findNovelMarkerPage
import com.pixiv.reader.core.network.session.webSessionToken
import com.pixiv.reader.feature.discover.state.fetchIllustPage
import com.pixiv.reader.feature.discover.state.fetchNovelPage
import com.pixiv.reader.feature.discover.state.filteredBy
import com.pixiv.reader.shared.*
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.HttpUrl.Companion.toHttpUrl

/** App API 的下一页会自动附带当前会话，连同本地快照恢复的游标一起校验。 */
internal fun trustedCursor(value: String, host: String = "app-api.pixiv.net"): String {
    val url = value.toHttpUrl()
    require(url.isHttps && url.host == host && url.port == 443 &&
        url.username.isEmpty() && url.password.isEmpty() && url.fragment == null)
    return value
}

private fun <T> Pageable<T>.page(mapper: (T) -> Work?) =
    Page(items.orEmpty().mapNotNull(mapper).filter { it.id > 0 }, nextPageUrl?.takeIf { it.isNotBlank() })

private fun Pageable<Illust>.images() = page { it.work() }
private fun Pageable<Novel>.books() = page { it.work() }
private fun Pageable<UserPreview>.people() = page { p ->
    p.user?.work()?.copy(
        muted = p.is_muted == true,
        date = p.illusts.firstOrNull()?.create_date.orEmpty(),
        previews = p.illusts.take(3).map { item ->
            item.work().copy(cardCover = item.image_urls?.square_medium ?: item.image_urls?.medium)
        },
    )
}

internal class DesktopCatalog(private val connection: DesktopConnection) : Catalog {
    private val api get() = connection.clients.appApi

    private val novels = SeriesDetailCache()
    private val manga = SeriesDetailCache()

    override suspend fun fillSeries(
        target: MutableStateFlow<Map<Long, SeriesDetailInfo>>,
        ids: List<Long>,
        novels: Boolean,
    ) {
        val cache = if (novels) this.novels else manga
        SeriesDetailLoader(cache).backfillInfos(target, ids, concurrency = 4) { id ->
            if (novels) api.getNovelSeries(id).toDetailInfo() else api.getIllustSeries(id).toDetailInfo()
        }
    }

    override suspend fun sourceThumbnail(url: String): ByteArray {
        check(connection.isCurrent())
        return connection.search.thumbnail(url).also { check(connection.isCurrent()) }
    }

    override suspend fun findSources(image: SearchImage, key: String): SourceResults {
        check(connection.isCurrent())
        return connection.search.find(image, key).also { check(connection.isCurrent()) }
    }

    override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
        check(connection.isCurrent())
        val page = when (query.feed) {
            Feed.ALL_FOLLOWING -> combined(query, cursor)
            Feed.LATER, Feed.HISTORY -> error("Use Library.list")
            else -> remote(query, cursor?.let { trustedCursor(it) })
        }
        check(connection.isCurrent())
        return page
    }

    private suspend fun combined(q: Query, cursor: String?): Page<Work> = coroutineScope {
        val parts = cursor?.split('\n', limit = 2)
        suspend fun page(index: Int, feed: Feed): Page<Work> {
            val value = parts?.getOrNull(index)
            if (cursor != null && value.isNullOrEmpty()) return Page(emptyList())
            return remote(q.copy(feed = feed), value?.let { trustedCursor(it) })
        }
        val images = async { page(0, if (q.id == 0L) Feed.FOLLOWING else Feed.USER_WORKS) }
        val novels = async { page(1, if (q.id == 0L) Feed.NOVEL_FOLLOWING else Feed.USER_NOVELS) }
        val left = images.await()
        val right = novels.await()
        val next = if (left.cursor == null && right.cursor == null) null
            else left.cursor.orEmpty() + "\n" + right.cursor.orEmpty()
        Page((left.items + right.items).sortedByDescending { it.date }, next)
    }

    private suspend fun remote(q: Query, next: String?): Page<Work> {
        val restrict = if (q.privateOnly) "private" else "public"
        val uid = if (q.id != 0L) q.id else connection.uid
        val date = q.date.ifBlank { null }
        val sort = q.sort.ifBlank { null }
        return when (q.feed) {
            Feed.HOME -> (next?.let { api.getNextIllusts(it) } ?: if (q.contentType == "ugoira") {
                api.searchIllusts(word = "動画", sort = "date_desc", contentType = "ugoira")
            } else api.getRecommendedIllusts(true)).images()
            Feed.MANGA -> (next?.let { api.getNextIllusts(it) } ?: api.getRecommendedManga()).images()
            Feed.NOVELS -> (next?.let { api.getNextNovels(it) } ?: api.getRecommendedNovels()).books()
            Feed.FOLLOWING -> (next?.let { api.getNextIllusts(it) } ?: api.getFollowingIllusts("all")).images()
            Feed.NOVEL_FOLLOWING -> (next?.let { api.getNextNovels(it) } ?: api.getFollowingNovels("all")).books()
            Feed.FOLLOWING_USERS -> (next?.let { api.getNextUsers(it) } ?: api.getFollowingUsers(uid, restrict)).people()
            Feed.BOOKMARK_USERS -> (next?.let { api.getNextUsers(it) } ?: api.getIllustBookmarkUsers(q.id)).people()
            Feed.RELATED_USERS -> (next?.let { api.getNextUsers(it) } ?: api.getRelatedUsers(uid)).people()
            Feed.USER_RANK -> (next?.let { api.getNextUsers(it) } ?: api.getRecommendedUsers()).people()
            Feed.AI_RANK, Feed.ERA_RANK, Feed.WALLPAPER_RANK,
            Feed.ILLUST_RANK, Feed.MANGA_RANK -> (next?.let { api.getNextIllusts(it) } ?: api.getRanking(
                sort ?: when (q.feed) {
                    Feed.MANGA_RANK -> "day_manga"
                    Feed.AI_RANK -> "day_ai"
                    else -> "day"
                }, date,
            )).images()
            Feed.NOVEL_RANK -> (next?.let { api.getNextNovels(it) } ?: api.getRankingNovels(sort ?: "day", date)).books()
            Feed.SEARCH -> {
                val request = requireNotNull(q.request)
                (next?.let { api.getNextIllusts(it).filteredBy(request.effectiveFilters) }
                    ?: api.fetchIllustPage(request)).images()
            }
            Feed.SEARCH_NOVELS -> {
                val request = requireNotNull(q.request)
                (next?.let { api.getNextNovels(it).filteredBy(request.effectiveFilters) }
                    ?: api.fetchNovelPage(request)).books()
            }
            Feed.SEARCH_USERS -> (next?.let { api.getNextUsers(it) } ?: api.searchUsers(q.text)).people()
            Feed.BOOKMARKS -> (next?.let { api.getNextIllusts(it) } ?: api.getUserBookmarkedIllusts(
                uid, restrict, q.text.ifBlank { null },
            )).images()
            Feed.BOOKMARK_NOVELS -> (next?.let { api.getNextNovels(it) } ?: api.getUserBookmarkedNovels(
                uid, restrict, q.text.ifBlank { null },
            )).books()
            Feed.USER_WORKS -> (next?.let { api.getNextIllusts(it) } ?: api.getUserIllusts(
                uid, q.contentType.ifBlank { "illust" },
            )).images()
            Feed.USER_NOVELS -> (next?.let { api.getNextNovels(it) } ?: api.getUserNovels(uid)).books()
            Feed.RELATED -> (next?.let { api.getNextIllusts(it) } ?: api.getRelatedIllusts(q.id)).images()
            Feed.SERIES -> (next?.let { api.getNextNovelSeriesDetail(it) } ?: api.getNovelSeries(q.id)).let {
                if (next == null) novels.put(q.id, it.toDetailInfo())
                val info = it.novel_series_detail
                it.books().copy(watched = info?.watchlist_added, series = info?.let { detail ->
                    Work(q.id, Kind.SERIES, detail.title.orEmpty(), detail.user.creator(),
                        caption = (detail.caption?.takeIf(String::isNotBlank) ?: detail.display_text).plainText(),
                        pageCount = detail.content_count, novelSeries = true, wordCount = detail.total_character_count,
                        concluded = detail.is_concluded, bookmarked = detail.watchlist_added == true)
                })
            }
            Feed.MANGA_SERIES -> (next?.let { api.getNextIllustSeries(it) } ?: api.getIllustSeries(q.id)).let {
                val info = it.illust_series_detail
                if (next == null) manga.put(q.id, it.toDetailInfo())
                it.images().copy(watched = info?.watchlist_added, series = info?.let { detail ->
                    Work(q.id, Kind.SERIES, detail.title.orEmpty(), detail.user.creator(),
                        caption = detail.caption.plainText(), captionHtml = detail.caption,
                        pageCount = detail.series_work_count, bookmarked = detail.watchlist_added == true)
                })
            }
            Feed.USER_NOVEL_SERIES -> (next?.let { api.getNextNovelSeries(it) } ?: api.getUserNovelSeries(uid)).page {
                Work(it.id, Kind.SERIES, it.title.orEmpty(), it.user.creator(), caption = it.caption.plainText(),
                    pageCount = it.content_count, novelSeries = true, wordCount = it.total_character_count,
                    concluded = it.is_concluded, bookmarked = it.watchlist_added)
            }
            Feed.USER_MANGA_SERIES -> (next?.let { api.getNextMangaSeries(it) } ?: api.getUserIllustSeries(uid)).page {
                Work(it.id, Kind.SERIES, it.title.orEmpty(), it.user.creator(), it.cover_image_urls?.best(),
                    caption = it.caption.plainText(), pageCount = it.series_work_count, date = it.create_date.orEmpty())
            }
            Feed.WATCH_NOVELS, Feed.WATCH_MANGA -> {
                val novels = q.feed == Feed.WATCH_NOVELS
                val result = next?.let { api.getNextWatchlist(it) }
                    ?: if (novels) api.getWatchlistNovel() else api.getWatchlistManga()
                result.page {
                    if (it.isMasked) null else Work(it.id, Kind.SERIES, it.title.orEmpty(), it.user.creator(),
                        date = it.last_published_content_datetime.orEmpty(), link = it.url,
                        pageCount = it.published_content_count, novelSeries = novels, bookmarked = true,
                        latestId = it.latest_content_id)
                }
            }
            Feed.ARTICLES -> (next?.let { api.getNextArticles(it) } ?: api.getArticles("all")).page {
                Work(it.id, Kind.ARTICLE, (it.pure_title ?: it.title).plainText(), Creator(0, "pixivision"),
                    it.thumbnail, date = it.publish_date.orEmpty(), link = it.article_url,
                    tags = listOfNotNull(it.subcategory_label))
            }
            Feed.NOTIFICATIONS -> (next?.let { api.getNextNotifications(it) }
                ?: if (q.id > 0) api.getNotificationMore(q.id) else api.getNotifications()).page {
                Work(it.id, Kind.ARTICLE, it.content?.text.plainText(), Creator(0, "pixiv"),
                    it.content?.right_image ?: it.content?.left_image, date = it.created_datetime.orEmpty(),
                    link = it.target_url, notificationId = it.id, notice = it.toInboxItem())
            }
            else -> error("Unsupported source")
        }
    }

    override suspend fun detail(work: Work): Work = when {
        work.isNovel -> requireNotNull(api.getNovel(work.id).novel).let { it.work().copy(captionHtml = it.caption) }
        work.isImage -> requireNotNull(api.getIllust(work.id).illust).let { it.work().copy(captionHtml = it.caption) }
        work.kind == Kind.USER -> api.getUserDetail(work.id).let { detail ->
            val user = requireNotNull(detail.user)
            user.work().copy(authorInfo = user.authorInfo(detail.profile))
        }
        else -> work
    }

    override val premium get() = connection.premium
    override val translations: Translations get() = connection.translations
    override val comics: ComicSource get() = connection.sites
    override val fanbox: FanboxSource get() = connection.sites

    override suspend fun trending() = api.getTrendingTags("illust").trend_tags.take(10).mapNotNull {
        val term = it.tag?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
        Trend(term, it.translated_name?.trim()?.takeIf(String::isNotEmpty) ?: term)
    }.distinctBy { it.term }

    override suspend fun suggestions(word: String) =
        api.searchAutocomplete(word).tags.take(8).mapNotNull { it.name }

    override suspend fun searchOptions(): SearchOptions {
        val data = api.searchOptions(word = "")
        return SearchOptions(
            tools = data.illust?.tool?.options.orEmpty(),
            genres = data.novel?.genre?.options.orEmpty().map { SearchGenreOption(it.id, it.label) },
            languages = data.novel?.lang?.options.orEmpty().map { SearchLangOption(it.code, it.name) },
        )
    }

    override suspend fun bookmarkDetails(work: Work): BookmarkDetails {
        check(connection.isCurrent())
        val result = if (work.isNovel) api.getNovelBookmarkDetail(work.id) else api.getIllustBookmarkDetail(work.id)
        check(connection.isCurrent())
        val detail = requireNotNull(result.bookmark_detail)
        return BookmarkDetails(detail.restrict == "private", detail.tags.mapNotNull { it.name })
    }

    override suspend fun bookmarkTags(novel: Boolean, privateOnly: Boolean): List<String> {
        check(connection.isCurrent())
        val restrict = if (privateOnly) "private" else "public"
        val result = if (novel) api.getNovelBookmarkTags(connection.uid, restrict)
            else api.getIllustBookmarkTags(connection.uid, restrict)
        check(connection.isCurrent())
        return result.tags.mapNotNull { it.name }
    }

    override suspend fun bookmark(work: Work, value: Boolean, privateOnly: Boolean, tags: List<String>) {
        require(work.isImage || work.isNovel)
        val restrict = if (privateOnly) "private" else "public"
        if (work.isNovel) {
            if (value) api.bookmarkNovel(work.id, restrict, tags) else api.unbookmarkNovel(work.id)
        } else {
            if (value) api.bookmarkIllust(work.id, restrict, tags) else api.unbookmarkIllust(work.id)
        }
    }

    override suspend fun follow(id: Long, value: Boolean, privateOnly: Boolean) {
        if (value) api.followUser(id, if (privateOnly) "private" else "public") else api.unfollowUser(id)
    }

    override suspend fun mutedHistory(): MutedHistory {
        val rows = api.getMutedHistory()
        return MutedHistory(
            rows.mute_users.orEmpty().map { it.user?.authorInfo() },
            rows.mute_tags.orEmpty().map { it.translated_name ?: it.tag_name.orEmpty() },
        )
    }

    override suspend fun isUserBlocked(id: Long): Boolean? {
        if (webSessionToken(connection.webCookie()).isNullOrBlank()) return null
        val result = connection.clients.webApi.getWebUserDetail(id)
        return result.takeIf { it.error == false }?.body?.isBlocking
    }

    override suspend fun changeUserBlock(id: Long, blocked: Boolean) {
        submitUserBlock(webSessionToken(connection.webCookie()), id, blocked, connection.clients.webApi::saveBlock)
            .getOrThrow()
    }

    override suspend fun marker(novelId: Long): Int? = findNovelMarkerPage(novelId) { cursor ->
        check(connection.isCurrent())
        api.getNovelMarkers(cursor).also { check(connection.isCurrent()) }
    }

    override suspend fun mark(novelId: Long, page: Int?) {
        require(novelId > 0 && (page == null || page > 0))
        check(connection.isCurrent())
        if (page == null) api.removeNovelMarker(novelId) else api.addNovelMarker(novelId, page)
        check(connection.isCurrent())
    }

    override suspend fun watch(seriesId: Long, novel: Boolean, add: Boolean) {
        if (novel) {
            if (add) api.addWatchlistNovel(seriesId) else api.removeWatchlistNovel(seriesId)
        } else {
            if (add) api.addWatchlistManga(seriesId) else api.removeWatchlistManga(seriesId)
        }
    }

    override suspend fun comments(work: Work, cursor: String?, parentId: Long?): Page<Comment> {
        val data = when {
            cursor != null -> api.getNextComments(trustedCursor(cursor))
            parentId != null -> api.getCommentReplies(if (work.isNovel) "novel" else "illust", parentId)
            work.isNovel -> api.getNovelComments(work.id)
            else -> api.getIllustComments(work.id)
        }
        return Page(data.comments.orEmpty().map {
            Comment(it.id, it.user.creator(), it.comment.orEmpty(), it.date.orEmpty(), it.has_replies, it.stamp?.stamp_url,
                it.parent_comment?.user?.name)
        }, data.next_url)
    }

    override suspend fun stickers() = api.getStamps().stamps.mapNotNull { item ->
        item.stamp_url?.takeIf { it.isNotBlank() && item.stamp_id > 0 }?.let { Sticker(item.stamp_id, it) }
    }

    override suspend fun post(work: Work, text: String, parentId: Long?, stamp: Long?) {
        require(work.isImage || work.isNovel)
        require(if (stamp == null) text.isNotBlank() else stamp > 0 && text.isEmpty())
        if (work.isNovel) api.postNovelComment(work.id, text, parentId, stamp)
        else api.postIllustComment(work.id, text, parentId, stamp)
    }

    override suspend fun deleteComment(commentId: Long, novel: Boolean) {
        api.deleteComment(if (novel) "novel" else "illust", commentId)
    }

    override suspend fun animation(id: Long): AnimationInfo {
        val meta = requireNotNull(api.getUgoiraMetadata(id).ugoira_metadata)
        val zip = requireNotNull(meta.zip_urls?.large ?: meta.zip_urls?.medium)
        return AnimationInfo(zip, meta.frames.orEmpty().mapNotNull { row ->
            row.file?.let { AnimationFrame(it, (row.delay ?: 100).coerceIn(10, 60_000)) }
        })
    }
}
