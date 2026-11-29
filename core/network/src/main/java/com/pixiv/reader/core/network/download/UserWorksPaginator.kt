package com.pixiv.reader.core.network.download

import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.MetaPage
import com.pixiv.api.model.MetaSinglePage
import com.pixiv.api.model.Novel
import com.pixiv.api.model.User
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.database.entity.BatchDownloadItemEntity
import com.pixiv.reader.core.network.model.bestCoverUrl
import com.pixiv.reader.core.network.model.toPages

data class ScannedBatchItem(
    val artifactKey: String,
    val targetType: String,
    val targetId: Long,
    val format: String,
    val scopeKey: String,
    val title: String,
    val expectedPageCount: Int,
    val metaJson: String?,
)

data class ScanPageOutcome(
    val items: List<ScannedBatchItem>,
    val nextPhase: String,
    val nextUrl: String?,
    val nextCollectedInPhase: Int,
    val stalled: Boolean = false,
)

/**
 * 用户作品分页扫描器：按 phase（illust / manga / novel）逐页扫描，
 * 执行 R-18/动图过滤、每类筛选后上限截断、重复 ID 与游标停滞防死循环。
 */
object UserWorksPaginator {

    fun isIllustR18(illust: Illust): Boolean = (illust.x_restrict ?: 0) != 0

    fun isNovelR18(novel: Novel): Boolean =
        (novel.x_restrict ?: 0) != 0 || novel.is_x_restricted == true

    fun initialPhase(spec: BatchDownloadSpec): String =
        spec.enabledPhases().firstOrNull() ?: BatchDownloadEntity.PHASE_DONE

    fun nextPhaseAfter(spec: BatchDownloadSpec, currentPhase: String): String {
        val phases = spec.enabledPhases()
        val idx = phases.indexOf(currentPhase)
        return if (idx >= 0 && idx + 1 < phases.size) {
            phases[idx + 1]
        } else {
            BatchDownloadEntity.PHASE_DONE
        }
    }

    fun processIllustPage(
        spec: BatchDownloadSpec,
        currentPhase: String,
        currentUrl: String?,
        collectedInPhase: Int,
        illusts: List<Illust>,
        rawNextUrl: String?,
        seenKeys: MutableSet<String>,
        visitedUrls: Set<String>,
    ): ScanPageOutcome {
        val remaining = remainingBudget(spec.maxPerCategory, collectedInPhase)
        val accepted = mutableListOf<ScannedBatchItem>()
        var collected = collectedInPhase

        for (illust in illusts) {
            if (remaining != null && accepted.size >= remaining) break
            if (illust.id <= 0L) continue
            // 首期不含动图大批量导出
            if (illust.isGif()) continue
            if (spec.excludeR18 && isIllustR18(illust)) continue
            val key = ArtifactKey.illust(illust.id)
            if (!seenKeys.add(key)) continue
            val expectedPages = illust.page_count.coerceAtLeast(1)
            accepted += ScannedBatchItem(
                artifactKey = key,
                targetType = "illust",
                targetId = illust.id,
                format = "",
                scopeKey = "",
                title = illust.title.orEmpty(),
                expectedPageCount = expectedPages,
                metaJson = encodeIllustMeta(illust),
            )
            collected++
        }

        val reachedLimit = spec.maxPerCategory > 0 && collected >= spec.maxPerCategory
        val normalizedNext = rawNextUrl?.takeIf { it.isNotBlank() }
        if (reachedLimit || normalizedNext == null) {
            return ScanPageOutcome(
                items = accepted,
                nextPhase = nextPhaseAfter(spec, currentPhase),
                nextUrl = null,
                nextCollectedInPhase = 0,
            )
        }
        val stalled = normalizedNext == currentUrl || normalizedNext in visitedUrls
        if (stalled) {
            return ScanPageOutcome(
                items = accepted,
                nextPhase = currentPhase,
                nextUrl = normalizedNext,
                nextCollectedInPhase = collected,
                stalled = true,
            )
        }
        return ScanPageOutcome(
            items = accepted,
            nextPhase = currentPhase,
            nextUrl = normalizedNext,
            nextCollectedInPhase = collected,
        )
    }

    fun processNovelPage(
        spec: BatchDownloadSpec,
        currentUrl: String?,
        collectedInPhase: Int,
        novels: List<Novel>,
        rawNextUrl: String?,
        seenKeys: MutableSet<String>,
        visitedUrls: Set<String>,
    ): ScanPageOutcome {
        val remaining = remainingBudget(spec.maxPerCategory, collectedInPhase)
        val accepted = mutableListOf<ScannedBatchItem>()
        var collected = collectedInPhase

        for (novel in novels) {
            if (remaining != null && accepted.size >= remaining) break
            if (novel.id <= 0L) continue
            if (spec.excludeR18 && isNovelR18(novel)) continue
            val key = ArtifactKey.novel(novel.id, spec.novelFormat, scopeKey = "")
            if (!seenKeys.add(key)) continue
            accepted += ScannedBatchItem(
                artifactKey = key,
                targetType = "novel",
                targetId = novel.id,
                format = spec.novelFormat,
                scopeKey = "",
                title = novel.title.orEmpty(),
                expectedPageCount = 1,
                metaJson = null,
            )
            collected++
        }

        val reachedLimit = spec.maxPerCategory > 0 && collected >= spec.maxPerCategory
        val normalizedNext = rawNextUrl?.takeIf { it.isNotBlank() }
        if (reachedLimit || normalizedNext == null) {
            return ScanPageOutcome(
                items = accepted,
                nextPhase = nextPhaseAfter(spec, BatchDownloadEntity.PHASE_NOVEL),
                nextUrl = null,
                nextCollectedInPhase = 0,
            )
        }
        val stalled = normalizedNext == currentUrl || normalizedNext in visitedUrls
        if (stalled) {
            return ScanPageOutcome(
                items = accepted,
                nextPhase = BatchDownloadEntity.PHASE_NOVEL,
                nextUrl = normalizedNext,
                nextCollectedInPhase = collected,
                stalled = true,
            )
        }
        return ScanPageOutcome(
            items = accepted,
            nextPhase = BatchDownloadEntity.PHASE_NOVEL,
            nextUrl = normalizedNext,
            nextCollectedInPhase = collected,
        )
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
            artifactKey = item.artifactKey,
            targetType = item.targetType,
            targetId = item.targetId,
            format = item.format,
            scopeKey = item.scopeKey,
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

    private fun JsonObject.optString(key: String, default: String): String =
        get(key)?.takeIf { !it.isJsonNull }?.asString ?: default

    private fun JsonObject.optInt(key: String, default: Int): Int =
        get(key)?.takeIf { !it.isJsonNull }?.asInt ?: default

    private fun JsonObject.optLong(key: String, default: Long): Long =
        get(key)?.takeIf { !it.isJsonNull }?.asLong ?: default

    private fun JsonObject.optBoolean(key: String, default: Boolean): Boolean =
        get(key)?.takeIf { !it.isJsonNull }?.asBoolean ?: default

    private fun remainingBudget(maxPerCategory: Int, collectedInPhase: Int): Int? =
        if (maxPerCategory > 0) (maxPerCategory - collectedInPhase).coerceAtLeast(0) else null
}
