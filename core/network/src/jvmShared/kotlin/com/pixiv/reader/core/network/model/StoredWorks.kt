package com.pixiv.reader.core.network.model

import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.MetaPage
import com.pixiv.api.model.MetaSinglePage
import com.pixiv.api.model.Series
import com.pixiv.api.model.Tag
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.config.coverAspectRatio
import com.pixiv.reader.core.common.model.BackupCard
import com.pixiv.reader.core.common.model.NovelCardData
import com.pixiv.reader.core.common.model.StoredCategory
import com.pixiv.reader.core.common.model.StoredPayload
import com.pixiv.reader.core.common.model.cardCoverUrl
import com.pixiv.reader.core.common.model.restoredSlots
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.shared.Creator
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.cardWork

private val storedGson = Gson()

// 完整插画的标签是对象，扁平快照的标签是字符串。先识别格式，不能把后者直接交给 Illust。
private fun JsonObject.fullImage(): Boolean = !has("kind") && (
    has("page_count") || has("image_urls") || has("user") || has("meta_pages") ||
        has("illust_ai_type") || has("is_bookmarked") || has("type")
    )

fun StoredPayload.image(
    gson: Gson = storedGson,
    width: Int = 0,
    height: Int = 0,
    includeAccountState: Boolean = false,
    type: String = "illust",
): Illust {
    val parsed = json?.let { raw ->
        runCatching {
            val tree = JsonParser.parseString(raw).asJsonObject
            if (tree.fullImage()) gson.fromJson(tree, Illust::class.java).takeIf { it.id == id } else {
                val card = gson.fromJson(tree, BackupCard::class.java)
                val slots = card.originalUrls.restoredSlots()
                val single = slots.singleOrNull()?.takeIf(String::isNotBlank)
                Illust(
                    id = id, title = card.title, type = card.kind?.lowercase() ?: type,
                    image_urls = ImageUrls(medium = card.coverUrl),
                    user = User(id = card.authorId, name = card.authorName, profile_image_urls = ImageUrls(medium = card.authorAvatarUrl)),
                    tags = card.tags.orEmpty().filterNotNull().map { Tag(it) },
                    series = card.seriesId?.let { Series(it, card.seriesTitle) },
                    create_date = card.publishDate, width = card.width, height = card.height,
                    page_count = card.pageCount, total_bookmarks = card.favoriteCount ?: card.bookmarks.takeIf { it > 0 },
                    meta_pages = slots.takeIf { it.size > 1 || card.pageCount > 1 }?.map { url ->
                        MetaPage(ImageUrls(original = url.takeIf(String::isNotBlank)))
                    },
                    meta_single_page = single?.let(::MetaSinglePage),
                    is_muted = card.serverMuted, x_restrict = if (card.isR18) 1 else 0,
                    illust_ai_type = if (card.isAi) 2 else 0,
                    is_bookmarked = if (includeAccountState) tree["isBookmarked"]?.takeIf { it.isJsonPrimitive }?.asBoolean else null,
                )
            }
        }.getOrNull()
    } ?: return Illust(id = id, title = title, type = type, image_urls = ImageUrls(medium = cover), width = width, height = height)
    val fallbackSize = coverAspectRatio(parsed.width, parsed.height) == null && coverAspectRatio(width, height) != null
    return parsed.copy(
        title = parsed.title?.takeIf(String::isNotBlank) ?: title,
        image_urls = if (parsed.cardCoverUrl() == null && !cover.isNullOrBlank()) {
            (parsed.image_urls ?: ImageUrls()).copy(medium = cover)
        } else parsed.image_urls,
        width = if (fallbackSize) width else parsed.width,
        height = if (fallbackSize) height else parsed.height,
        tags = parsed.tags?.filterNotNull(),
        is_bookmarked = parsed.is_bookmarked.takeIf { includeAccountState },
    )
}

// 旧快照缺失的字符串可能为 null，计数为 0。逐项向数据库行回退，避免覆盖已有作者和计数。
fun StoredPayload.novel(
    gson: Gson = storedGson,
    fallback: NovelCardData = NovelCardData(id, title.orEmpty(), cover, 0L, "", null, null, null, null, 0, 0),
    requireValidId: Boolean = false,
    includeAccountState: Boolean = false,
): NovelCardData {
    val parsed = json?.let { runCatching { gson.fromJson(it, NovelCardData::class.java) }.getOrNull() }
        ?.takeIf { !requireValidId || it.id > 0 } ?: return fallback
    val author: String? = parsed.authorName
    return parsed.copy(
        id = id, title = parsed.title.orEmpty().ifBlank { fallback.title },
        coverUrl = parsed.coverUrl?.takeIf(String::isNotBlank) ?: fallback.coverUrl,
        authorId = parsed.authorId.takeIf { it > 0 } ?: fallback.authorId,
        authorName = author ?: fallback.authorName,
        authorAvatarUrl = parsed.authorAvatarUrl ?: fallback.authorAvatarUrl,
        publishDate = parsed.publishDate ?: fallback.publishDate,
        seriesTitle = parsed.seriesTitle ?: fallback.seriesTitle, seriesId = parsed.seriesId ?: fallback.seriesId,
        favoriteCount = parsed.favoriteCount.takeIf { it > 0 } ?: fallback.favoriteCount,
        wordCount = parsed.wordCount.takeIf { it > 0 } ?: fallback.wordCount,
        tags = parsed.tags.orEmpty().filterNotNull(), isFavorite = includeAccountState && parsed.isFavorite,
    )
}

fun StoredPayload.entry(type: String, later: Boolean): UserEntry? = when (StoredCategory.find(type)) {
    StoredCategory.ILLUST -> {
        val image = image(type = type)
        // 记录中的原图只用于离线索引和导出，不能把它们当作联网详情页已经拉取的预览。
        val work = image.cardWork(ThumbImageQuality.MEDIUM).copy(
            originals = image.toPages().originalUrls(), muted = image.visible == false || image.is_muted == true,
        )
        UserEntry(work, image, null)
    }
    StoredCategory.NOVEL -> UserEntry(novel(requireValidId = later).cardWork(), null, null)
    StoredCategory.USER -> {
        val creator = Creator(id, title.orEmpty(), cover)
        UserEntry(Work(id, Kind.USER, creator.name, creator, cover), null, null)
    }
    null -> null
}
