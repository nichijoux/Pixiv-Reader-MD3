package com.pixiv.reader.core.common.model

import com.pixiv.api.model.Novel

fun Novel.toCardData(): NovelCardData = NovelCardData(
    id = id,
    title = title.orEmpty(),
    coverUrl = image_urls?.square_medium ?: image_urls?.medium,
    authorId = user?.id ?: 0L,
    authorName = user?.name.orEmpty(),
    authorAvatarUrl = user?.profile_image_urls?.best(),
    publishDate = create_date,
    seriesTitle = series?.title,
    seriesId = series?.id,
    favoriteCount = total_bookmarks ?: 0,
    wordCount = text_length ?: 0,
    tags = tags.orEmpty()
        .take(6)
        .map { it.translated_name ?: it.name ?: "" }
        .filter { it.isNotBlank() },
    isFavorite = is_bookmarked == true,
    serverMuted = is_muted == true,
    isR18 = isR18(),
    isAi = isAi(),
)
