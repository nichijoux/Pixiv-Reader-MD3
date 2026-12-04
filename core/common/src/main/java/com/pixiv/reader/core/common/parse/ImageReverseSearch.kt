package com.pixiv.reader.core.common.parse

import java.net.URLEncoder

/** 常见二次元以图搜图引擎链接构造器（SauceNAO / Ascii2D）。 */
object ImageReverseSearch {

    const val SAUCENAO_HOME = "https://saucenao.com/"
    const val ASCII2D_HOME = "https://ascii2d.net/"

    fun saucenaoUrl(imageUrl: String): String {
        val trimmed = imageUrl.trim()
        if (trimmed.isEmpty()) return SAUCENAO_HOME
        return "https://saucenao.com/search.php?url=${URLEncoder.encode(trimmed, Charsets.UTF_8.name())}"
    }

    fun ascii2dUrl(imageUrl: String): String {
        val trimmed = imageUrl.trim()
        if (trimmed.isEmpty()) return ASCII2D_HOME
        return "https://ascii2d.net/search/url/${URLEncoder.encode(trimmed, Charsets.UTF_8.name())}"
    }
}
