package com.pixiv.reader.core.ui.component.text

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString

// Android 与桌面共享 Jsoup 实现，其他目标仅需实现解析部分。
expect fun parseCaptionHtml(
    html: String,
    linkColor: Color,
    onLinkClick: (String) -> Unit = {},
    onUrlClick: ((String) -> Unit)? = null,
): AnnotatedString

expect fun extractPlainTextFromCaptionHtml(html: String): String
