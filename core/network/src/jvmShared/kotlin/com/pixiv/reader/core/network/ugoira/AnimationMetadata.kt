package com.pixiv.reader.core.network.ugoira

import com.pixiv.reader.shared.AnimationInfo
import com.pixiv.api.model.GifFrame
import com.pixiv.api.model.UgoiraMetadata
import com.pixiv.reader.core.common.config.detailImage
import com.pixiv.reader.core.common.media.ANIMATION_FRAME_LIMIT
import com.pixiv.reader.core.common.media.AnimationFrame
import com.pixiv.reader.core.common.media.frameDuration

fun UgoiraMetadata.archiveUrl(highQuality: Boolean): String? = detailImage(zip_urls?.medium, zip_urls?.large, highQuality)

fun List<GifFrame?>.animationFrames(): List<AnimationFrame> {
    return mapNotNull { row ->
        row?.file?.let { AnimationFrame(it, frameDuration(row.delay)) }
    }.also { require(it.isNotEmpty()) }
}

fun UgoiraMetadata.animationInfo(
    highQuality: Boolean,
    noArchive: () -> String = { "Missing animation archive" },
    noFrames: () -> String = { "Missing animation frames" },
): AnimationInfo {
    val zip = checkNotNull(archiveUrl(highQuality), noArchive)
    val rows = frames.orEmpty()
    check(rows.size in 1..ANIMATION_FRAME_LIMIT, noFrames)
    return AnimationInfo(zip, rows.animationFrames())
}
