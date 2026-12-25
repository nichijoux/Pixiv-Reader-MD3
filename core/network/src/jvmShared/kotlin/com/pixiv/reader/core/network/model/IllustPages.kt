package com.pixiv.reader.core.network.model

import com.pixiv.api.model.Illust
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.MetaPage
import com.pixiv.reader.core.common.config.detailImage

data class IllustPageInfo(
    val displayUrl: String?,
    val originalUrl: String?,
    val width: Int = 0,
    val height: Int = 0,
) {
    fun image(preferOriginal: Boolean) = detailImage(displayUrl, originalUrl, preferOriginal)
}

// 缺图保留原槽位。只有第一页能使用作品尺寸，预览地址不写入原图快照。
fun Illust.toPages(): List<IllustPageInfo> {
    val pages: List<MetaPage?> = meta_pages.orEmpty()
    fun page(index: Int, urls: ImageUrls?, single: String? = null): IllustPageInfo {
        val original = single?.takeIf(String::isNotBlank) ?: urls?.original?.takeIf(String::isNotBlank)
        val preview = urls?.large?.takeIf(String::isNotBlank) ?: urls?.medium?.takeIf(String::isNotBlank)
        return IllustPageInfo(
            displayUrl = detailImage(preview, original, false) ?: urls?.best()?.takeIf(String::isNotBlank),
            originalUrl = original,
            width = if (index == 0) width.coerceAtLeast(0) else 0,
            height = if (index == 0) height.coerceAtLeast(0) else 0,
        )
    }
    return if (page_count > 1 || pages.size > 1) {
        pages.mapIndexed { index, entry -> page(index, entry?.image_urls) }
    } else {
        listOf(page(0, image_urls ?: pages.firstOrNull()?.image_urls, meta_single_page?.original_image_url))
    }
}

fun List<IllustPageInfo>.originalUrls(): List<String> =
    if (none { it.originalUrl != null }) emptyList() else map { it.originalUrl.orEmpty() }
