package com.pixiv.reader.feature.fanbox.ui

import android.content.Context
import android.content.Intent
import android.net.Uri

/** fanbox.cc（含子域）进 App 内可见 WebView，站外走系统浏览器。 */
internal fun openFanboxLink(
    context: Context,
    url: String,
    title: String,
    onOpenWeb: (String, String) -> Unit,
) {
    val target = parseWebUrl(url) ?: return
    val host = target.host.lowercase()
    if (host == "fanbox.cc" || host.endsWith(".fanbox.cc")) {
        if (!target.scheme.equals("https", true) || target.port !in listOf(-1, 443)) return
        onOpenWeb(url, title)
    } else {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
}
