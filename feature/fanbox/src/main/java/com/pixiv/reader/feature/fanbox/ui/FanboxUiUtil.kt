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
    val host = runCatching { Uri.parse(url).host }.getOrNull()
    if (host == "fanbox.cc" || host?.endsWith(".fanbox.cc") == true) {
        onOpenWeb(url, title)
    } else {
        // 站外链接交系统浏览器（解析/启动失败静默忽略）
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
    }
}
