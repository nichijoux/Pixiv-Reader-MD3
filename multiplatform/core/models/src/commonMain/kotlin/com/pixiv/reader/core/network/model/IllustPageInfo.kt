package com.pixiv.reader.core.network.model

import com.pixiv.reader.core.common.config.detailImage
import com.pixiv.reader.shared.Kind
import com.pixiv.reader.shared.Work

data class IllustPageInfo(
    val displayUrl: String?,
    val originalUrl: String?,
    val width: Int = 0,
    val height: Int = 0,
) {
    fun image(preferOriginal: Boolean) = detailImage(displayUrl, originalUrl, preferOriginal)
}

fun Work.detailPages(): List<IllustPageInfo> {
    if (!isImage) return emptyList()
    val count = if (kind == Kind.UGOIRA) 1 else maxOf(pages.size, originals.size, 1)
    return List(count) { index ->
        val first = index == 0
        IllustPageInfo(
            displayUrl = pages.getOrNull(index)?.takeIf(String::isNotBlank)
                ?: cover?.takeIf { first && originals.getOrNull(index).isNullOrBlank() },
            originalUrl = originals.getOrNull(index)?.takeIf(String::isNotBlank),
            width = if (first) width else 0, height = if (first) height else 0,
        )
    }
}
