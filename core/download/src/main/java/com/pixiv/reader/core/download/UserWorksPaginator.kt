package com.pixiv.reader.core.download

import com.pixiv.reader.core.network.model.work
import com.pixiv.reader.core.common.download.DownloadTarget
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.MetaPage
import com.pixiv.api.model.MetaSinglePage
import com.pixiv.api.model.Novel
import com.pixiv.api.model.User
import com.pixiv.reader.core.database.entity.BatchDownloadItemEntity
import com.pixiv.reader.core.network.model.bestCoverUrl
import com.pixiv.reader.core.network.model.toPages
import com.pixiv.reader.core.network.util.optBoolean
import com.pixiv.reader.core.network.util.optInt
import com.pixiv.reader.core.network.util.optLong
import com.pixiv.reader.core.network.util.optString

class ScannedBatchItem(
    val target: DownloadTarget,
    val title: String,
    val expectedPageCount: Int,
    val metaJson: String?,
)

object UserWorksPaginator {
    fun illustrations(
        scanner: AuthorScan,
        cursor: ScanCursor,
        illusts: List<Illust>,
        next: String?,
        visited: Set<String>,
    ) = scanner.collect(cursor, visited, illusts, next, Illust::work, { it.user?.id }) { illust, target ->
        ScannedBatchItem(target, illust.title.orEmpty(), illust.page_count.coerceAtLeast(1), encodeIllustMeta(illust))
    }

    fun novels(
        scanner: AuthorScan,
        cursor: ScanCursor,
        novels: List<Novel>,
        next: String?,
        visited: Set<String>,
    ) = scanner.collect(cursor, visited, novels, next, Novel::work, { it.user?.id }) { novel, target ->
        ScannedBatchItem(target, novel.title.orEmpty(), 1, null)
    }

    fun toEntities(
        batchId: Long,
        startOrderIndex: Int,
        scanned: List<ScannedBatchItem>,
        now: Long = System.currentTimeMillis(),
    ): List<BatchDownloadItemEntity> = scanned.mapIndexed { idx, item ->
        BatchDownloadItemEntity(
            batchId = batchId,
            orderIndex = startOrderIndex + idx,
            artifactKey = item.target.artifactKey,
            targetType = item.target.type,
            targetId = item.target.id,
            format = item.target.format,
            scopeKey = item.target.scope,
            title = item.title,
            expectedPageCount = item.expectedPageCount,
            metaJson = item.metaJson,
            status = BatchDownloadItemEntity.STATUS_PENDING,
            updatedAt = now,
        )
    }

    /** 持久化精简作品元数据，执行阶段可直接复用而无需逐张再调 getIllust()。 */
    fun encodeIllustMeta(illust: Illust): String {
        val pages = illust.toPages()
        val pagesJson = JsonArray()
        pages.forEach { p ->
            pagesJson.add(
                JsonObject().apply {
                    if (p.originalUrl != null) addProperty("original", p.originalUrl)
                    if (p.displayUrl != null) addProperty("display", p.displayUrl)
                },
            )
        }
        return JsonObject().apply {
            addProperty("id", illust.id)
            addProperty("title", illust.title.orEmpty())
            addProperty("create_date", illust.create_date)
            addProperty("type", illust.type.orEmpty())
            if (illust.bestCoverUrl != null) addProperty("coverUrl", illust.bestCoverUrl)
            addProperty("width", illust.width)
            addProperty("height", illust.height)
            addProperty("pageCount", illust.page_count.coerceAtLeast(1))
            addProperty("bookmarks", illust.total_bookmarks ?: 0)
            addProperty("isBookmarked", illust.is_bookmarked == true)
            illust.user?.let { u ->
                addProperty("userId", u.id)
                addProperty("userName", u.name.orEmpty())
            }
            add("pages", pagesJson)
        }.toString()
    }

    fun decodeIllustMeta(raw: String?): Illust? = runCatching {
        if (raw.isNullOrBlank()) return null
        val obj = JsonParser.parseString(raw).asJsonObject
        val id = obj.optLong("id", 0L)
        if (id <= 0L) return null
        val pageCount = obj.optInt("pageCount", 1).coerceAtLeast(1)
        val coverUrl = obj.optString("coverUrl", "").takeIf { it.isNotEmpty() }
        val pagesArr = obj.getAsJsonArray("pages")
        val metaPages = mutableListOf<MetaPage>()
        var singleOriginal: String? = null
        var singleDisplay: String? = null
        if (pagesArr != null) {
            for (i in 0 until pagesArr.size()) {
                val p = pagesArr[i]?.takeIf { it.isJsonObject }?.asJsonObject ?: continue
                val orig = p.optString("original", "").takeIf { it.isNotEmpty() }
                val disp = p.optString("display", "").takeIf { it.isNotEmpty() }
                if (pageCount > 1) {
                    metaPages += MetaPage(image_urls = ImageUrls(large = disp, medium = disp, original = orig))
                } else if (i == 0) {
                    singleOriginal = orig
                    singleDisplay = disp
                }
            }
        }
        val userId = obj.optLong("userId", 0L)
        val userName = obj.optString("userName", "").takeIf { it.isNotEmpty() }
        Illust(
            id = id,
            title = obj.optString("title", ""),
            create_date = obj.optString("create_date", "").ifBlank { null },
            type = obj.optString("type", "").takeIf { it.isNotEmpty() },
            image_urls = ImageUrls(
                medium = coverUrl ?: singleDisplay,
                large = singleDisplay ?: coverUrl,
                original = singleOriginal,
            ),
            meta_pages = if (pageCount > 1) metaPages else null,
            meta_single_page = singleOriginal?.let { MetaSinglePage(original_image_url = it) },
            user = if (userId > 0L || userName != null) User(id = userId, name = userName) else null,
            page_count = pageCount,
            width = obj.optInt("width", 0),
            height = obj.optInt("height", 0),
            total_bookmarks = obj.optInt("bookmarks", 0),
            is_bookmarked = obj.optBoolean("isBookmarked", false),
        )
    }.getOrNull()
}
