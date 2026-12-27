package com.pixiv.reader.feature.fanbox.ui

internal class WebOrigin(val host: String, val defaultHttps: Boolean)

internal expect fun webOrigin(url: String): WebOrigin?

/** FANBOX 及其子域只允许标准 HTTPS 地址在应用内打开，其他站点交给系统浏览器。 */
fun openFanboxLink(
    url: String,
    title: String,
    onOpenWeb: (String, String) -> Unit,
    onExternal: (String) -> Unit,
) {
    val target = webOrigin(url) ?: return
    val host = target.host.lowercase()
    if (host == "fanbox.cc" || host.endsWith(".fanbox.cc")) {
        if (target.defaultHttps) onOpenWeb(url, title)
    } else onExternal(url)
}
