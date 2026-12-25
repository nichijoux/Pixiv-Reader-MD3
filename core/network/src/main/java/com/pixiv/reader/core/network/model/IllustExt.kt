package com.pixiv.reader.core.network.model

import com.pixiv.api.model.Illust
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
    val originals = toPages().originalUrls()
    if (originals.isNotEmpty()) {
        put("originalUrls", org.json.JSONArray(originals))
    }
}.toString()
