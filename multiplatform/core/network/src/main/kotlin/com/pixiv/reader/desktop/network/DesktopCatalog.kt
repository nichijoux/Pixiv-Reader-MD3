package com.pixiv.reader.desktop.network

import com.pixiv.reader.core.network.feed.PixivCatalog
import com.pixiv.reader.core.network.feed.trustedCursor
import com.pixiv.reader.core.data.UserBlocks
import com.pixiv.reader.core.data.WebUserBlocks
import com.pixiv.reader.core.network.feed.PixivComments
import com.pixiv.reader.core.network.model.detailWork
import com.pixiv.reader.core.network.favorite.PixivRelations
import com.pixiv.reader.core.data.profileWork
import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.network.model.creator
import com.pixiv.reader.core.network.ugoira.animationInfo
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.data.muteList
import com.pixiv.reader.core.network.feed.artworkDetail
import com.pixiv.reader.core.network.feed.novelDetail
import com.pixiv.reader.core.network.feed.userProfile
import com.pixiv.reader.core.network.comic.ComicSource
import com.pixiv.reader.core.network.fanbox.FanboxSource
import com.pixiv.reader.core.network.novel.mark
import com.pixiv.reader.core.network.novel.marker
import com.pixiv.reader.shared.*
import kotlinx.coroutines.flow.MutableStateFlow

internal class DesktopCatalog(private val connection: () -> DesktopConnection) :
    PixivCatalog<Work>({ connection().app }, showMasked = false, entry = { work, _, _ -> work }),
    Catalog, RelationSource by PixivRelations({ connection().app }), UserBlocks by WebUserBlocks({ connection().web }),
    CommentSource<Comment, Sticker> by PixivComments(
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

    override suspend fun fetch(query: Query, cursor: String?): Page<Work> {
        if (query.feed != Feed.SERIES && query.feed != Feed.MANGA_SERIES) return super.fetch(query, cursor)
        val next = cursor?.let { trustedCursor(it) }
        return request {
            if (query.feed == Feed.SERIES) seriesCaches.novel(query.id, next).seriesWorks { it.work() }
            else seriesCaches.manga(query.id, next).seriesWorks { it.work() }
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

    override suspend fun mutedHistory(): MutedHistory = request { api.getMutedHistory().muteList() }

    override suspend fun marker(novelId: Long) = request { api.marker(novelId) }

    override suspend fun mark(novelId: Long, page: Int?) = request { api.mark(novelId, page) }

    override suspend fun animation(id: Long) =
        requireNotNull(request { api.getUgoiraMetadata(id) }.ugoira_metadata).animationInfo(highQuality = true)
}
