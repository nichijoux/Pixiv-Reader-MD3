package com.pixiv.reader.core.common.model

import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.config.ThumbImageQuality
import com.pixiv.reader.core.common.config.chooseCover

// 只投影展示字段，历史、屏蔽和下载仍各自保留完整对象。
data class IllustCardFields(
    val title: String,
    val cover: String?,
    val authorAvatar: String?,
    val tags: List<String>,
    val pageCount: Int,
    val bookmarks: Int,
    val isAi: Boolean,
)

private fun String?.present() = this?.takeIf(String::isNotBlank)

fun ImageUrls.squareCover(): String? = square_medium.present() ?: medium.present() ?: fallbackCover()

private fun ImageUrls.fallbackCover() = large.present() ?: small.present() ?: url.present() ?: original.present()

fun ImageUrls.avatar(): String? = best().present() ?: squareCover() ?: px_170x170.present()
    ?: px_50x50.present() ?: px_16x16.present()

fun Illust.cardCoverUrl(quality: ThumbImageQuality = ThumbImageQuality.MEDIUM): String? {
    val urls = image_urls
    val medium = urls?.medium.present() ?: urls?.square_medium.present()
    val first = meta_pages?.firstOrNull()?.image_urls
    return quality.chooseCover(medium, urls?.large)
        ?: first?.medium.present() ?: first?.squareCover() ?: urls?.fallbackCover()
}

fun Illust.cardFields(quality: ThumbImageQuality = ThumbImageQuality.MEDIUM) = IllustCardFields(
    title = title.orEmpty(),
    cover = cardCoverUrl(quality),
    authorAvatar = user?.profile_image_urls?.avatar(),
    tags = tags.detailTagNames(),
    pageCount = page_count.coerceAtLeast(1),
    bookmarks = total_bookmarks ?: 0,
    isAi = isAi(),
)

fun UserPreview.previewIllusts(): List<Illust> = illusts.orEmpty().asSequence().filterNotNull()
    .filter { it.visible != false && it.is_muted != true && it.image_urls?.squareCover() != null }
    .take(3).toList()
