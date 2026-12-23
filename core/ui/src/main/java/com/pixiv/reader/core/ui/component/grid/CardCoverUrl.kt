package com.pixiv.reader.core.ui.component.grid

import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.config.ThumbImageQuality

fun Illust.cardCoverUrl(quality: ThumbImageQuality): String? = when (quality) {
    ThumbImageQuality.LARGE -> image_urls?.large ?: image_urls?.medium ?: image_urls?.square_medium
    ThumbImageQuality.MEDIUM -> image_urls?.medium ?: image_urls?.square_medium
}
