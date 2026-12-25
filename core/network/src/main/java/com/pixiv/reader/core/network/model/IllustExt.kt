package com.pixiv.reader.core.network.model

import com.pixiv.api.model.Illust
import com.pixiv.api.model.MetaPage
import com.pixiv.reader.core.common.model.cardCoverUrl

val Illust.bestCoverUrl: String?
    get() = cardCoverUrl()

/** 卡片快照 JSON：浏览历史与下载索引的 payloadJson 共用同一 schema。 */
fun Illust.snapshotPayload(includeBookmarkState: Boolean = true): String = org.json.JSONObject().apply {
    put("id", id)
    put("title", title.orEmpty())
    put("coverUrl", bestCoverUrl)
    put("width", width)
    put("height", height)
    put("bookmarks", total_bookmarks ?: 0)
    put("pageCount", page_count)
    if (includeBookmarkState) put("isBookmarked", is_bookmarked == true)
    val originals = toPages().mapNotNull { it.originalUrl?.takeIf(String::isNotBlank) }
    if (originals.isNotEmpty()) {
        put("originalUrls", org.json.JSONArray(originals))
    }
}.toString()

data class IllustPageInfo(
    val displayUrl: String?,
    val originalUrl: String?,
    val width: Int = 0,
    val height: Int = 0,
)

/** 多图取 meta_pages（首图复用作品宽高），单图取 image_urls / meta_single_page；其余页宽高由网页接口或解码尺寸补齐。 */
fun Illust.toPages(): List<IllustPageInfo> {
    val coverWidth = width.coerceAtLeast(0)
    val coverHeight = height.coerceAtLeast(0)
    return if (page_count > 1) {
        val pages: List<MetaPage?> = meta_pages.orEmpty()
        pages.mapIndexed { index, mp ->
            val urls = mp?.image_urls
            IllustPageInfo(
                displayUrl = urls?.large ?: urls?.medium,
                originalUrl = urls?.original,
                width = if (index == 0) coverWidth else 0,
                height = if (index == 0) coverHeight else 0,
            )
        }
    } else {
        val urls = image_urls
        listOf(
            IllustPageInfo(
                displayUrl = urls?.large ?: urls?.medium,
                originalUrl = meta_single_page?.original_image_url ?: urls?.original,
                width = coverWidth,
                height = coverHeight,
            ),
        )
    }
}
