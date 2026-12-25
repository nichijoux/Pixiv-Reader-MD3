package com.pixiv.reader.core.common.download

import com.google.gson.JsonObject
import com.google.gson.JsonParser

object DownloadPageScope {
    private const val DOWNLOAD_PAGE = "downloadPageIndex"

    fun withPageIndex(payload: String?, index: Int?): String? {
        if (index == null || index < 0) return payload
        val snapshot = payload?.let { JsonParser.parseString(it).asJsonObject } ?: JsonObject()
        snapshot.addProperty(DOWNLOAD_PAGE, index)
        return snapshot.toString()
    }

    fun pageIndex(payload: String?, scope: String = ""): Int? =
        checkedIndex(scope, payload?.let { pageIndexFrom(JsonParser.parseString(it).asJsonObject) })

    fun checkedIndex(scope: String, snapshotIndex: Int?): Int? {
        if (scope.isEmpty()) return snapshotIndex
        val index = requireNotNull(pageNumber(scope))
        require(snapshotIndex == null || snapshotIndex == index)
        return index
    }

    // 已标记为单页的记录若损坏，拒绝读取，避免重试或分享时扩大到整部作品。
    fun pageIndexFrom(snapshot: JsonObject): Int? {
        val value = snapshot.get(DOWNLOAD_PAGE) ?: return null
        require(value.isJsonPrimitive && value.asJsonPrimitive.isNumber)
        return value.asString.toInt().also { require(it >= 0) }
    }
}
