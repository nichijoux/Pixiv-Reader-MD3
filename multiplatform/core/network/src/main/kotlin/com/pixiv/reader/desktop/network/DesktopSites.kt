package com.pixiv.reader.desktop.network

import com.pixiv.api.PixivConstants
import com.pixiv.api.network.ComicApi
import com.pixiv.api.network.FanboxApi
import com.pixiv.reader.core.common.model.ComicChapterEntry
import com.pixiv.reader.core.common.model.ComicDetails
import com.pixiv.reader.core.common.model.ComicFront
import com.pixiv.reader.core.common.model.ComicTile
import com.pixiv.reader.core.network.fanbox.*
import com.pixiv.reader.core.network.model.chapterEntry
import com.pixiv.reader.core.network.model.details
import com.pixiv.reader.core.network.model.promotion
import com.pixiv.reader.core.network.model.tile
import com.pixiv.reader.shared.*
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.io.IOException

/** 站点客户端不共享 App API 的 Bearer 和 Cookie。受限正文交给官方浏览器处理。 */
internal class DesktopSites(
    private val connection: DesktopConnection,
    internal val cookie: String = "",
) : ComicSource, FanboxSource, AutoCloseable {
    private val lifetime = RequestLifetime()

    private suspend fun <T> request(block: suspend () -> T) =
        connection.request { lifetime.request(block) }

    override fun close() = lifetime.close()

    private fun service(host: String, origin: String): Retrofit {
        val client = connection.network.configure(OkHttpClient.Builder())
            .followRedirects(false)
            .addInterceptor { chain ->
                val request = chain.request()
                if (!connection.isCurrent() || !request.url.isHttps || request.url.host != host ||
                    request.url.port != 443) throw IOException("Site unavailable")
                val headers = request.newBuilder()
                    .header("User-Agent", PixivConstants.WEB_USER_AGENT)
                    .header("Origin", origin)
                    .header("Referer", "$origin/")
                    .header("Accept", "application/json")
                if (host == "api.fanbox.cc") {
                    if (connection.fanbox !== this) throw IOException("Cookie changed")
                    if (cookie.isNotEmpty()) headers.header("Cookie", cookie)
                } else {
                    headers.header("X-Requested-With", "pixivcomic")
                }
                chain.proceed(headers.build())
            }.build()
        return Retrofit.Builder().baseUrl("https://$host/").client(client)
            .addConverterFactory(GsonConverterFactory.create()).build()
    }

    private val comic by lazy { service("comic.pixiv.net", "https://comic.pixiv.net").create(ComicApi::class.java) }
    private val fanbox by lazy { service("api.fanbox.cc", "https://www.fanbox.cc").create(FanboxApi::class.java) }

    override suspend fun front(): ComicFront {
        val data = requireNotNull(request { comic.top() }.data)
        return ComicFront(data.banners.orEmpty().map { it.promotion() },
            data.recentUpdatedOfficialWorks.orEmpty().distinctBy { it.id }.map { it.tile() })
    }

    override suspend fun labels() = request { comic.weeklyRankingLabels() }.data?.labels.orEmpty()

    override suspend fun rankings(label: String, weekly: Boolean): List<ComicTile> {
        val data = request { if (weekly) comic.weeklyRanking(label).data else comic.popularityRanking(label).data }
        return requireNotNull(data).ranking.orEmpty().distinctBy { it.id }.map { it.tile() }
    }

    override suspend fun find(text: String, page: Int) =
        request { comic.searchWorks(text, page) }.data?.officialWorks.orEmpty().map { it.tile() }

    override suspend fun work(id: Long): ComicDetails = requireNotNull(request { comic.work(id) }.data?.officialWork).details()

    override suspend fun chapters(id: Long, ascending: Boolean): List<ComicChapterEntry> =
        requireNotNull(request { comic.episodes(id, if (ascending) "asc" else "desc") }.data).episodes.orEmpty()
            .filter { it.episode != null }
            .distinctBy { it.episode?.id?.takeIf { id -> id > 0 } ?: it }
            .map { it.chapterEntry() }

    override suspend fun posts(cursor: String?): Page<FanboxPostPreview>? {
        if (cookie.isEmpty()) return null
        return try {
            val response = request {
                if (cursor == null) fanbox.postListHome()
                else fanbox.postListHomeByUrl(trustedCursor(cursor, "api.fanbox.cc"))
            }
            val result = requireNotNull(response.body)
            Page(result.items.map { it.postPreview() }, result.nextPageUrl)
        } catch (e: HttpException) {
            if (e.code() == 401) null else throw e
        }
    }

    override suspend fun creators(): List<FanboxCreatorPreview> =
        requireNotNull(request { fanbox.creatorListRecommended() }.body).creators.orEmpty()
            .distinctBy { it.creatorId ?: it.user?.userId ?: it }
            .map { it.creatorPreview() }

    override suspend fun article(postId: String): FanboxArticle {
        val post = requireNotNull(request { fanbox.postGet(postId) }.body?.post)
        return FanboxArticle(post.postPreview(), parseFanboxBody(post), post.body == null && !post.isRestricted)
    }

    override suspend fun plans(creator: String) =
        requireNotNull(request { fanbox.planListCreator(creator) }.body).plans.orEmpty().map { it.planPreview() }

    override suspend fun replies(postId: String): List<FanboxCommentPreview>? = try {
        val response = requireNotNull(request { fanbox.postGetComments(postId) }.body)
        response.commentList?.items.orEmpty().map { it.commentPreview() }
    } catch (e: HttpException) {
        if (e.code() == 403 || e.response()?.errorBody()?.string()?.contains("PLEDGE", true) == true) null else throw e
    }
}
