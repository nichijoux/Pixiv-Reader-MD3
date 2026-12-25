package com.pixiv.reader.feature.user.data

import com.google.gson.Gson
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Series
import com.pixiv.api.model.Tag
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.config.coverAspectRatio
import com.pixiv.reader.core.common.model.BackupCard
import com.pixiv.reader.core.common.model.portableCard
import com.pixiv.reader.core.common.model.cardCoverUrl
import com.pixiv.reader.core.common.model.NovelCardData

/** Gson 线程安全但创建有开销，整个模块共享一个实例。 */
internal val USER_PAYLOAD_GSON = Gson()

// 桌面历史和稍后再看共用扁平卡片。标签是字符串，直接按 Android 的 Tag 对象读会丢掉整张卡。
private fun String?.desktopIllust(gson: Gson, id: Long, title: String?, cover: String?): Illust? {
    if (this == null || "\"kind\"" !in this) return null
    val card = runCatching { gson.fromJson(this, BackupCard::class.java).portableCard() }.getOrNull() ?: return null
    val type = card.kind?.lowercase() ?: return null
    return Illust(
        id = id, title = card.title ?: title, type = type,
        image_urls = ImageUrls(medium = card.coverUrl?.takeIf(String::isNotBlank) ?: cover),
        user = User(id = card.authorId, name = card.authorName, profile_image_urls = ImageUrls(medium = card.authorAvatarUrl)),
        tags = card.tags.orEmpty().filterNotNull().map { Tag(it) },
        series = card.seriesId?.let { Series(it, card.seriesTitle) },
        create_date = card.publishDate, width = card.width, height = card.height, page_count = card.pageCount,
        total_bookmarks = card.favoriteCount ?: card.bookmarks, is_muted = card.serverMuted,
        x_restrict = if (card.isR18) 1 else 0, illust_ai_type = if (card.isAi) 2 else 0,
    )
}

/**
 * 快照是手写的 org.json 扁平字段，须逐字段映射（不能直接反序列化 Illust）：
 * 缺宽高会让卡片固定高度裁剪中间，故解析失败一律回退 fallback 最小数据。
 */
internal fun restoreIllust(
    payloadJson: String?,
    fallbackId: Long,
    fallbackTitle: String?,
    fallbackCoverUrl: String?,
    fallbackWidth: Int = 0,
    fallbackHeight: Int = 0,
    includeAccountState: Boolean = true,
): Illust {
    payloadJson.desktopIllust(USER_PAYLOAD_GSON, fallbackId, fallbackTitle, fallbackCoverUrl)?.let {
        return if (coverAspectRatio(it.width, it.height) == null && coverAspectRatio(fallbackWidth, fallbackHeight) != null) {
            it.copy(width = fallbackWidth, height = fallbackHeight)
        } else it
    }
    val parsed = payloadJson?.let {
        runCatching { org.json.JSONObject(it) }.getOrNull()
    }
    if (parsed != null) {
        val width = parsed.optInt("width")
        val height = parsed.optInt("height")
        val useSnapshotSize = coverAspectRatio(width, height) != null
        return Illust(
            id = parsed.optLong("id", fallbackId),
            title = parsed.optString("title").ifEmpty { fallbackTitle.orEmpty() },
            image_urls = ImageUrls(medium = parsed.optString("coverUrl").ifEmpty { fallbackCoverUrl.orEmpty() }),
            width = if (useSnapshotSize) width else fallbackWidth,
            height = if (useSnapshotSize) height else fallbackHeight,
            total_bookmarks = parsed.optInt("bookmarks").takeIf { it != 0 },
            page_count = parsed.optInt("pageCount"),
            is_bookmarked = if (includeAccountState && parsed.has("isBookmarked")) parsed.optBoolean("isBookmarked") else null,
        )
    }
    return Illust(
        id = fallbackId,
        title = fallbackTitle,
        image_urls = ImageUrls(medium = fallbackCoverUrl),
        width = fallbackWidth,
        height = fallbackHeight,
    )
}

internal fun restoreIllust(
    payloadJson: String?,
    gson: Gson = USER_PAYLOAD_GSON,
    fallbackId: Long,
    fallbackTitle: String?,
    fallbackCoverUrl: String?,
): Illust {
    payloadJson.desktopIllust(gson, fallbackId, fallbackTitle, fallbackCoverUrl)?.let { return it }
    val parsed = payloadJson?.let {
        runCatching { gson.fromJson(it, Illust::class.java) }.getOrNull()
    }
    if (parsed != null && parsed.id != 0L) return parsed.copy(
        title = parsed.title?.takeIf(String::isNotBlank) ?: fallbackTitle,
        image_urls = if (parsed.cardCoverUrl() == null && !fallbackCoverUrl.isNullOrBlank()) {
            (parsed.image_urls ?: ImageUrls()).copy(medium = fallbackCoverUrl)
        } else parsed.image_urls,
        tags = parsed.tags?.filterNotNull(),
        is_bookmarked = null,
    )
    return Illust(id = fallbackId, title = fallbackTitle, image_urls = ImageUrls(medium = fallbackCoverUrl))
}

/**
 * Gson 用 UnsafeAllocator 绕过 Kotlin 构造器：JSON 缺失的非空字段会被置 null 且不抛异常，
 * 因此必须字段级补默认值，否则 NovelCard 渲染 NPE 闪退。fallback 里可空参数传 null 表示不回填。
 */
internal fun restoreNovelCardData(
    payloadJson: String?,
    gson: Gson = USER_PAYLOAD_GSON,
    fallbackId: Long,
    fallbackTitle: String?,
    fallbackCoverUrl: String?,
    fallbackAuthorName: String? = null,
    fallbackAuthorAvatarUrl: String? = null,
    fallbackPublishDate: String? = null,
    fallbackSeriesTitle: String? = null,
    fallbackSeriesId: Long? = null,
    fallbackFavoriteCount: Int = 0,
    fallbackWordCount: Int = 0,
    requireValidId: Boolean = false,
    includeAccountState: Boolean = true,
): NovelCardData {
    val parsed = payloadJson?.let {
        runCatching { gson.fromJson(it, NovelCardData::class.java) }.getOrNull()
    }
    if (parsed != null && (!requireValidId || parsed.id != 0L)) {
        val authorName: String? = parsed.authorName
        return NovelCardData(
            id = if (parsed.id != 0L) parsed.id else fallbackId,
            title = parsed.title.orEmpty().ifBlank { fallbackTitle.orEmpty() },
            coverUrl = parsed.coverUrl?.takeIf(String::isNotBlank) ?: fallbackCoverUrl,
            authorId = parsed.authorId,
            authorName = authorName ?: fallbackAuthorName ?: "",
            authorAvatarUrl = parsed.authorAvatarUrl ?: fallbackAuthorAvatarUrl,
            publishDate = parsed.publishDate ?: fallbackPublishDate,
            seriesTitle = parsed.seriesTitle ?: fallbackSeriesTitle,
            seriesId = parsed.seriesId ?: fallbackSeriesId,
            // 旧快照缺失整数字段时 Gson 填 0，仅大于 0 才覆盖历史实体兜底计数。
            favoriteCount = parsed.favoriteCount.takeIf { it > 0 } ?: fallbackFavoriteCount,
            wordCount = parsed.wordCount.takeIf { it > 0 } ?: fallbackWordCount,
            tags = parsed.tags.orEmpty().filterNotNull(),
            isFavorite = includeAccountState && parsed.isFavorite,
            serverMuted = parsed.serverMuted,
            isR18 = parsed.isR18,
            isAi = parsed.isAi,
        )
    }
    return NovelCardData(
        id = fallbackId,
        title = fallbackTitle.orEmpty(),
        coverUrl = fallbackCoverUrl,
        authorId = 0,
        authorName = fallbackAuthorName ?: "",
        authorAvatarUrl = fallbackAuthorAvatarUrl,
        publishDate = fallbackPublishDate,
        seriesTitle = fallbackSeriesTitle,
        seriesId = fallbackSeriesId,
        favoriteCount = fallbackFavoriteCount,
        wordCount = fallbackWordCount,
    )
}
