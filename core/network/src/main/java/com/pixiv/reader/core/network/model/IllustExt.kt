package com.pixiv.reader.core.network.model

import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.model.cardCoverUrl

val Illust.bestCoverUrl: String?
    get() = cardCoverUrl()

/** 卡片快照 JSON：浏览历史与下载索引的 payloadJson 共用同一 schema。 */
fun Illust.snapshotPayload(includeBookmarkState: Boolean = true): String = org.json.JSONObject().apply {
    val row = work()
    put("id", id)
    put("title", row.title)
    put("coverUrl", row.cover)
    put("width", row.width)
    put("height", row.height)
    put("bookmarks", row.favorites)
    put("pageCount", page_count)
    if (includeBookmarkState) put("isBookmarked", row.bookmarked)
    val originals = row.originals
    if (originals.isNotEmpty()) {
        put("originalUrls", org.json.JSONArray(originals))
    }
}.toString()
