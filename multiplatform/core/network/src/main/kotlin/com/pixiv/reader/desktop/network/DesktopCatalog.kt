package com.pixiv.reader.desktop.network

import com.pixiv.reader.core.network.feed.rankingEntries
import com.pixiv.reader.core.network.feed.PixivComments
import com.pixiv.reader.core.network.feed.followingEntries
import com.pixiv.reader.core.network.model.detailWork
import com.pixiv.reader.core.common.model.userRequest
import com.pixiv.reader.core.network.search.searchEntries
import com.pixiv.reader.core.common.model.PageBatch
import com.pixiv.reader.core.network.favorite.PixivRelations
import com.pixiv.reader.core.network.model.seriesWork
import com.pixiv.reader.core.data.profileWork
import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.network.model.creator
import com.pixiv.reader.core.network.model.plainText
import com.pixiv.reader.core.network.model.creatorWork
import com.pixiv.api.Pageable
import com.pixiv.reader.core.network.favorite.bookmarkTagNames
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.network.ugoira.animationInfo
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.data.muteList
import com.pixiv.reader.core.data.submitUserBlock
import com.pixiv.reader.core.data.readUserBlock
import com.pixiv.reader.core.network.feed.articlePage
import com.pixiv.reader.core.network.feed.artworkDetail
import com.pixiv.reader.core.network.feed.artworkPage
import com.pixiv.reader.core.network.feed.creatorRanking
import com.pixiv.reader.core.network.feed.homeTags
import com.pixiv.reader.core.network.feed.novelDetail
import com.pixiv.reader.core.network.feed.novelPage
import com.pixiv.reader.core.network.feed.pageAddress
import com.pixiv.reader.core.network.feed.relatedArtwork
import com.pixiv.reader.core.network.feed.userProfile
import com.pixiv.reader.core.network.feed.watches
import com.pixiv.reader.core.network.feed.notificationPage
import com.pixiv.reader.core.network.comic.ComicSource
import com.pixiv.reader.core.network.fanbox.FanboxSource
import com.pixiv.reader.core.network.novel.findNovelMarkerPage
import com.pixiv.reader.core.network.search.searchChoices
import com.pixiv.reader.core.network.search.suggestTagNames
import com.pixiv.reader.core.network.session.webSessionToken
import com.pixiv.reader.shared.*
import kotlinx.coroutines.flow.MutableStateFlow

/** App API 的下一页会自动附带当前会话，连同本地快照恢复的游标一起校验。 */
internal fun trustedCursor(value: String, host: String = "app-api.pixiv.net"): String {
    pageAddress(value, host)
    return value
}

private fun PageBatch<Work>.toPage() = Page(rows.orEmpty().filterNotNull(), cursor)

private fun <T : Any> Pageable<T>.page(mapper: (T) -> Work?): Page<Work> {
    val rows: List<T?> = items.orEmpty()
    return Page(rows.mapNotNull { it?.let(mapper)?.takeIf { work -> work.id > 0 } }, nextPageUrl?.takeIf(String::isNotBlank))
}

private fun Pageable<Illust>.images() = page { it.work() }
private fun Pageable<Novel>.books() = page { it.work() }
private fun Pageable<UserPreview>.people() = page { it.creatorWork() }

internal class DesktopCatalog(private val connection: () -> DesktopConnection) :
    PixivRelations({ connection().app }), Catalog, CommentSource<Comment, Sticker> by PixivComments(
        { connection().app },
        comment = {
            Comment(it.id, it.user.creator(), it.comment.orEmpty(), it.date.orEmpty(), it.has_replies,
                it.stamp?.stamp_url, it.parent_comment?.user?.name)
        },
        stamp = { item ->
            item.stamp_url?.takeIf { it.isNotBlank() && item.stamp_id > 0 }?.let { Sticker(item.stamp_id, it) }
        },
    ) {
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
        active.seriesCaches.fill(ids, target, novels)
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
        if (q.userRequest(uid) != null || q.feed == Feed.FOLLOWING || q.feed == Feed.NOVEL_FOLLOWING) {
            return api.followingEntries(q, uid, next) { work, _ -> work }.toPage()
        }
        return when (q.feed) {
            Feed.HOME, Feed.MANGA -> api.artworkPage(q.artworkType, next).images()
            Feed.NOVELS -> api.novelPage(NovelChannel.RECOMMEND, next).books()
            Feed.USER_RANK -> api.creatorRanking(q.rankingQuery(), next).people()
            in rankingFeeds -> api.rankingEntries(q.rankingQuery(), next) { work, _ -> work }
            Feed.SEARCH, Feed.SEARCH_NOVELS, Feed.SEARCH_USERS ->
                api.searchEntries(q, next) { work, _, _ -> work }.toPage()
            Feed.RELATED -> api.relatedArtwork(q.id, next).images()
            Feed.SERIES -> seriesCaches.novel(q.id, next).let {
                val info = it.novel_series_detail
                it.books().copy(watched = info?.watchlist_added, series = info?.seriesWork(q.id, novel = true))
            }
            Feed.MANGA_SERIES -> seriesCaches.manga(q.id, next).let {
                val info = it.illust_series_detail
                it.images().copy(watched = info?.watchlist_added, series = info?.seriesWork(q.id, novel = false))
            }
            Feed.WATCH_NOVELS, Feed.WATCH_MANGA -> api.watches(q.feed == Feed.WATCH_NOVELS, next, showMasked = false).toPage()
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
            work.isNovel -> requireNotNull(api.novelDetail(work.id)).detailWork()
            work.isImage -> requireNotNull(api.artworkDetail(work.id)).detailWork()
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

    override suspend fun bookmarkTags(novel: Boolean, privateOnly: Boolean) =
        connection().let { it.app.bookmarkTagNames(it.uid, novel, privateOnly) }

    override suspend fun mutedHistory(): MutedHistory = request { api.getMutedHistory().muteList() }

    override suspend fun isUserBlocked(id: Long): Boolean? = request {
        web.request { api.readUserBlock(webSessionToken(cookie), id) }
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

    override suspend fun animation(id: Long) =
        requireNotNull(request { api.getUgoiraMetadata(id) }.ugoira_metadata).animationInfo(highQuality = true)
}
