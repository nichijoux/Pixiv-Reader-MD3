package com.pixiv.reader.core.network.model

import com.google.gson.Gson
import com.pixiv.reader.core.common.model.storedFields
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.model.cardCoverUrl

val Illust.bestCoverUrl: String?
    get() = cardCoverUrl()

private val snapshotGson = Gson()

// 下载项可显示入队时的收藏状态，浏览历史不能带回上个账号的收藏标记。
fun Illust.snapshotPayload(includeBookmarkState: Boolean = true): String {
    val row = work()
    val payload = snapshotGson.toJsonTree(row.storedFields()).asJsonObject
    if (includeBookmarkState) payload.addProperty("isBookmarked", row.bookmarked)
    return snapshotGson.toJson(payload)
}
