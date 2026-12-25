package com.pixiv.reader.core.network.ugoira

import com.pixiv.api.model.GifFrame
import com.pixiv.api.model.UgoiraMetadata
import com.pixiv.reader.core.common.config.detailImage
import com.pixiv.reader.core.common.media.ANIMATION_FRAME_LIMIT
import com.pixiv.reader.core.common.media.AnimationFrame
import com.pixiv.reader.core.common.media.frameDuration

fun UgoiraMetadata.archiveUrl(highQuality: Boolean): String? = detailImage(zip_urls?.medium, zip_urls?.large, highQuality)

fun List<GifFrame?>.animationFrames(): List<AnimationFrame> {
    require(size in 1..ANIMATION_FRAME_LIMIT)
    return mapNotNull { row ->
        row?.file?.let { AnimationFrame(it, frameDuration(row.delay)) }
    }.also { require(it.isNotEmpty()) }
}
