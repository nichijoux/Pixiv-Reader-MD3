package com.pixiv.reader.feature.fanbox.ui

import org.w3c.dom.url.URL

internal actual fun webOrigin(url: String): WebOrigin? {
    // URL 构造器会自动修复缺少斜杠、反斜杠和空凭据，先检查原始地址。
    if (!url.startsWith("https://", true) && !url.startsWith("http://", true)) return null
    if (url.any { it == '\\' || it.isWhitespace() || it.isISOControl() }) return null
    val authority = url.substringAfter("://").takeWhile { it != '/' && it != '?' && it != '#' }
    if (authority.isEmpty() || '@' in authority || '%' in authority) return null
    val target = runCatching { URL(url) }.getOrNull() ?: return null
    return WebOrigin(target.hostname, target.protocol == "https:" && target.port.isEmpty())
}
