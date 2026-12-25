package com.pixiv.reader.core.common.model

import com.pixiv.api.model.Novel
import com.pixiv.api.model.Tag

// 详情的搜索词优先使用原名；小说卡片仍按原来的六个译名展示。
fun List<Tag?>?.detailTagNames() = orEmpty().mapNotNull { tag ->
    tag?.name?.trim()?.takeIf(String::isNotBlank) ?: tag?.translated_name?.trim()?.takeIf(String::isNotBlank)
}

fun Novel.toCardData(): NovelCardData = NovelCardData(
    id = id,
    title = title.orEmpty(),
    coverUrl = image_urls?.squareCover(),
    authorId = user?.id ?: 0L,
    authorName = user?.name.orEmpty(),
    authorAvatarUrl = user?.profile_image_urls?.avatar(),
    publishDate = create_date,
    seriesTitle = series?.title,
    seriesId = series?.id,
    favoriteCount = total_bookmarks ?: 0,
    wordCount = text_length ?: 0,
    tags = tags.orEmpty()
        .take(6)
        .filterNotNull()
        .mapNotNull { it.translated_name?.takeIf(String::isNotBlank) ?: it.name?.takeIf(String::isNotBlank) },
    isFavorite = is_bookmarked == true,
    serverMuted = is_muted == true,
    isR18 = isR18(),
    isAi = isAi(),
)
