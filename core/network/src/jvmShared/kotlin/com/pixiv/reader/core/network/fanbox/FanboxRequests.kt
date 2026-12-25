package com.pixiv.reader.core.network.fanbox

import com.pixiv.api.network.FanboxApi
import com.pixiv.reader.core.network.feed.pageAddress
import retrofit2.HttpException

internal const val FANBOX_API_HOST = "api.fanbox.cc"
internal const val FANBOX_SESSION_KEY = "FANBOXSESSID"

internal fun fanboxSession(cookie: String?): String? =
    cookie?.splitToSequence(';')?.map { it.trim() }?.firstOrNull { it.startsWith("$FANBOX_SESSION_KEY=") }
        ?.substringAfter('=')?.takeIf { it.isNotBlank() }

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
