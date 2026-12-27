package com.pixiv.reader.feature.fanbox.ui

import java.net.URI

/** 仅接受无 userInfo 的 http(s) 地址。 */
fun parseWebUrl(url: String?): URI? {
    if (url == null) return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()
    return uri.takeIf { (scheme == "http" || scheme == "https") && it.host != null && it.userInfo == null }
}

internal actual fun webOrigin(url: String): WebOrigin? {
    val target = parseWebUrl(url) ?: return null
    return WebOrigin(target.host, target.scheme.equals("https", true) && (target.port == -1 || target.port == 443))
}
