package com.pixiv.reader.core.network.novel

import com.pixiv.api.auth.SessionSnapshot
import com.pixiv.api.network.AppApi
import com.pixiv.api.PixivConstants
import com.pixiv.api.model.NovelMarkerResponse
import java.io.IOException
import okhttp3.HttpUrl.Companion.toHttpUrl

private val markerEndpoint = "${PixivConstants.APP_API_HOST}v2/novel/markers".toHttpUrl()

suspend fun AppApi.marker(
    novelId: Long,
    owner: () -> SessionSnapshot? = { null },
) = findNovelMarkerPage(novelId) { cursor -> getNovelMarkers(cursor, owner()) }

suspend fun AppApi.mark(novelId: Long, page: Int?, owner: SessionSnapshot? = null) {
    require(novelId > 0 && (page == null || page > 0))
    if (page == null) removeNovelMarker(novelId, owner) else addNovelMarker(novelId, page, owner)
}

suspend fun findNovelMarkerPage(
    novelId: Long,
    maxPages: Int = 200,
    fetchPage: suspend (Map<String, String>) -> NovelMarkerResponse,
): Int? {
    require(maxPages > 0)
    val visited = mutableSetOf<Map<String, String>>()
    var cursor = emptyMap<String, String>()
    repeat(maxPages) {
        if (!visited.add(cursor)) throw IOException("Novel marker pagination repeated a cursor")
        val response = fetchPage(cursor)
        response.marked_novels.firstNotNullOfOrNull { entry ->
            entry.novel_marker?.takeIf {
                entry.novel?.id == novelId && !it.is_cancelled && it.page > 0
            }?.page
        }?.let { return it }

        val next = response.next_url?.takeIf(String::isNotBlank) ?: return null
        val url = markerEndpoint.resolve(next)
        if (url == null || url.scheme != markerEndpoint.scheme || url.host != markerEndpoint.host ||
            url.port != markerEndpoint.port || url.encodedPath != markerEndpoint.encodedPath
        ) {
            throw IOException("Invalid novel marker pagination endpoint")
        }
        // 后续请求只转发查询参数，不把响应内的 URL 当作鉴权请求地址。
        cursor = url.queryParameterNames.associateWith { name ->
            val values = url.queryParameterValues(name)
            if (values.size != 1) throw IOException("Ambiguous novel marker pagination cursor")
            values.single().orEmpty()
        }
    }
    throw IOException("Novel marker pagination limit exceeded")
}
