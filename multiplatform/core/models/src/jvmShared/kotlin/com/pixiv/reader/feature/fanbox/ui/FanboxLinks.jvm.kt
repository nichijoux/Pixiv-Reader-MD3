package com.pixiv.reader.feature.fanbox.ui

import java.net.URI

/** 仅接受无 userInfo 的 http(s) 地址。 */
fun parseWebUrl(url: String?): URI? {
    if (url == null) return null
    val uri = runCatching { URI(url) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()
    return uri.takeIf { (scheme == "http" || scheme == "https") && it.host != null && it.userInfo == null }
}

/** fanbox.cc（含子域）进 App 内可见 WebView，站外走系统浏览器。 */
actual fun openFanboxLink(
    url: String,
    title: String,
    onOpenWeb: (String, String) -> Unit,
    onExternal: (String) -> Unit,
) {
    val target = parseWebUrl(url) ?: return
    val host = target.host.lowercase()
    if (host == "fanbox.cc" || host.endsWith(".fanbox.cc")) {
        if (!target.scheme.equals("https", true) || target.port !in listOf(-1, 443)) return
        onOpenWeb(url, title)
    } else {
        onExternal(url)
    }
}
