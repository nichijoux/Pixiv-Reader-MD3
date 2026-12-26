package com.pixiv.reader.core.network.fanbox

import com.pixiv.reader.core.network.SiteCalls
import com.pixiv.api.model.FanboxPost
import com.pixiv.api.network.FanboxApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import com.pixiv.reader.core.network.feed.pageAddress
import retrofit2.HttpException

internal const val FANBOX_API_HOST = "api.fanbox.cc"
internal const val FANBOX_SESSION_KEY = "FANBOXSESSID"

internal fun fanboxSession(cookie: String?): String? =
    cookie?.splitToSequence(';')?.map { it.trim() }?.firstOrNull { it.startsWith("$FANBOX_SESSION_KEY=") }
        ?.substringAfter('=')?.takeIf { it.isNotBlank() }

class FanboxCatalog(
    private val api: FanboxApi,
    private val hasSession: () -> Boolean,
    private val calls: SiteCalls,
    private val withBody: (suspend (String) -> FanboxPost?)? = null,
) : FanboxSource {
    override suspend fun posts(cursor: String?): FanboxFeedPage? = try {
        calls.request { api.homePosts(hasSession(), cursor) }
    } catch (_: FanboxLoginRequired) {
        null
    }

    override suspend fun creators() = calls.request { api.recommendedCreators() }
    override suspend fun article(postId: String) = calls.request { api.readArticle(postId, withBody) }
    override suspend fun plans(creator: String) = calls.request { api.creatorPlans(creator) }
    override suspend fun replies(postId: String) = calls.request { api.readOnlyReplies(postId) }
}

// 动态需要站点登录，推荐作者可匿名读取。只向原接口原样续传服务端游标。
suspend fun FanboxApi.homePosts(signedIn: Boolean, cursor: String?): FanboxFeedPage? {
    if (!signedIn) return null
    val response = try {
        if (cursor == null) postListHome() else {
            require(pageAddress(cursor, FANBOX_API_HOST).encodedPath == "/post.listHome")
            postListHomeByUrl(cursor)
        }
    } catch (e: HttpException) {
        if (e.code() == 401) return null
        throw e
    }
    val body = requireNotNull(response.body)
    val items = body.items.filterNotNull().filter { !it.id.isNullOrBlank() }.map { it.postPreview() }
    return FanboxFeedPage(items, body.nextPageUrl)
}

suspend fun FanboxApi.recommendedCreators(): List<FanboxCreatorPreview> =
    requireNotNull(creatorListRecommended().body).creators.orEmpty().filterNotNull()
        .distinctBy { it.creatorId?.takeIf(String::isNotBlank) ?: it.user?.userId ?: it }
        .map { it.creatorPreview() }

suspend fun FanboxApi.readArticle(
    postId: String,
    withBody: (suspend (String) -> FanboxPost?)? = null,
): FanboxArticle {
    require(postId.isNotBlank())
    val info = try {
        withBody?.invoke(postId)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
    currentCoroutineContext().ensureActive()
    val post = info ?: try {
        requireNotNull(postGet(postId).body?.post)
    } catch (e: HttpException) {
        if (e.code() == 401) throw FanboxLoginRequired()
        throw e
    }
    require(post.id == postId)
    return FanboxArticle(post.postPreview(), parseFanboxBody(post), post.body == null && !post.isRestricted)
}

suspend fun FanboxApi.creatorPlans(creator: String): List<FanboxPlanPreview> {
    require(creator.isNotBlank())
    return requireNotNull(planListCreator(creator).body).plans.orEmpty().filterNotNull().map {
        require(it.creatorId.isNullOrBlank() || it.creatorId == creator)
        it.planPreview()
    }
}

suspend fun FanboxApi.readOnlyReplies(postId: String): List<FanboxCommentPreview>? {
    require(postId.isNotBlank())
    val body = try {
        requireNotNull(postGetComments(postId).body)
    } catch (e: HttpException) {
        if (e.code() == 403) return null
        val reason = e.response()?.errorBody()?.charStream()?.use { reader ->
            val chars = CharArray(4096)
            chars.concatToString(0, reader.read(chars).coerceAtLeast(0))
        }
        if (reason?.contains("PLEDGE", ignoreCase = true) == true) return null
        throw e
    }
    return body.commentList?.items.orEmpty().filterNotNull().map { it.commentPreview() }
}
