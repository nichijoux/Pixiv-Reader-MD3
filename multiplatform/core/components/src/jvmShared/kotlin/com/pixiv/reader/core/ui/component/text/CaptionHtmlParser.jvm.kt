package com.pixiv.reader.core.ui.component.text

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import java.net.URI
import java.net.URLDecoder
import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/** pixiv 深链三类：捕获组拼成 `illusts:123` 形式的链接标识。 */
private val PIXIV_LINK_REGEX = Regex("pixiv://(illusts|novels|users)/(\\d+)")

/** 纯文本中的 http(s) 链接匹配，排除中文标点与括号。 */
private val PLAIN_HTTP_URL_REGEX = Regex(
    """https?://[^\s\p{Z}<>"“”‘’，。！？；：、（）【】《》]+""",
    RegexOption.IGNORE_CASE,
)

/** Pixiv 简介常见的外链中转路径（`/jump.php?...` 或 `https://www.pixiv.net/jump.php?...`）。 */
private val PIXIV_JUMP_PREFIX_REGEX = Regex(
    """^(?:https?://(?:www\.)?pixiv\.net)?/jump\.php\?""",
    RegexOption.IGNORE_CASE,
)

/**
 * 校验并标准化 http/https 链接：自动解包 Pixiv `/jump.php?...` 中转，
 * 拒绝 `javascript:` / `file:` / `intent:` 等非 http(s) 协议。
 */
internal fun resolveHttpUrl(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val unwrapped = if (PIXIV_JUMP_PREFIX_REGEX.containsMatchIn(trimmed)) {
        val query = trimmed.substringAfter('?', "")
        val encoded = if (query.startsWith("url=", ignoreCase = true)) {
            query.substring(4).substringBefore('&')
        } else {
            query
        }
        runCatching { URLDecoder.decode(encoded, "UTF-8") }.getOrNull()?.trim().orEmpty()
    } else {
        trimmed
    }
    val uri = runCatching { URI(unwrapped) }.getOrNull() ?: return null
    val scheme = uri.scheme?.lowercase()
    if ((scheme != "http" && scheme != "https") || uri.host.isNullOrBlank()) return null
    return unwrapped
}

/**
 * 把 Pixiv caption 的 HTML 片段（Jsoup 解析）转成 [AnnotatedString]：
 * `pixiv://illusts|novels|users/{id}` 走应用内跳转，`http://`/`https://`（含 `<a href>`、
 * Pixiv `/jump.php` 中转与纯文本网址）渲染为可点击外链；块级标签前后自动换行且连续换行最多压到两个，
 * 未知标签只保留文本。
 */
actual fun parseCaptionHtml(
    html: String,
    linkColor: Color,
    onLinkClick: (String) -> Unit,
    onUrlClick: ((String) -> Unit)?,
): AnnotatedString {
    if (html.isBlank()) return AnnotatedString("")
    val builder = AnnotatedString.Builder()
    var newlineCount = 0
    var hasContent = false
    val linkStyles = TextLinkStyles(
        style = SpanStyle(
            color = linkColor,
            textDecoration = TextDecoration.Underline,
        ),
    )

    // 已有一个换行时再追加 = 空行，最多两个连续换行
    fun appendBreak() {
        if (!hasContent) return
        val target = if (newlineCount >= 1) 2 else 1
        while (newlineCount < target) {
            builder.append('\n')
            newlineCount++
        }
    }

    fun buildUrlLink(url: String): LinkAnnotation.Url =
        LinkAnnotation.Url(
            url = url,
            styles = linkStyles,
            linkInteractionListener = onUrlClick?.let { listener ->
                { listener(url) }
            },
        )

    fun appendPlainSegment(text: String) {
        if (text.isEmpty()) return
        builder.append(text)
        hasContent = true
        newlineCount = 0
    }

    fun appendText(text: String, insideLink: Boolean) {
        // 换行完全由 <br>/块级标签控制，文本内的空白只压成单个空格
        val normalized = text.replace(Regex("\\s+"), " ")
        if (insideLink) {
            appendPlainSegment(normalized)
            return
        }
        var cursor = 0
        for (match in PLAIN_HTTP_URL_REGEX.findAll(normalized)) {
            val raw = match.value
            val cleaned = raw.trimEnd('.', ',', ';', '!', ')', ']', '*', '\'')
            val resolved = resolveHttpUrl(cleaned)
            if (resolved == null) continue
            val linkStart = match.range.first
            val linkEnd = linkStart + cleaned.length
            if (linkStart > cursor) {
                appendPlainSegment(normalized.substring(cursor, linkStart))
            }
            builder.pushLink(buildUrlLink(resolved))
            appendPlainSegment(cleaned)
            builder.pop()
            cursor = linkEnd
        }
        if (cursor < normalized.length) {
            appendPlainSegment(normalized.substring(cursor))
        }
    }

    fun visit(node: Node, insideLink: Boolean = false) {
        when (node) {
            is TextNode -> {
                val t = node.text()
                if (t.isNotEmpty()) appendText(t, insideLink)
            }
            is Element -> {
                when (node.tagName()) {
                    "br" -> appendBreak()
                    "script", "style", "noscript", "iframe", "head", "img", "figure", "svg" -> Unit // 丢弃
                    "strong", "b" -> {
                        builder.pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        node.childNodes().forEach { visit(it, insideLink) }
                        builder.pop()
                    }
                    "em", "i" -> {
                        builder.pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                        node.childNodes().forEach { visit(it, insideLink) }
                        builder.pop()
                    }
                    "u" -> {
                        builder.pushStyle(SpanStyle(textDecoration = TextDecoration.Underline))
                        node.childNodes().forEach { visit(it, insideLink) }
                        builder.pop()
                    }
                    "s", "del" -> {
                        builder.pushStyle(SpanStyle(textDecoration = TextDecoration.LineThrough))
                        node.childNodes().forEach { visit(it, insideLink) }
                        builder.pop()
                    }
                    "a" -> {
                        val href = node.attr("href")
                        val pixivMatch = PIXIV_LINK_REGEX.find(href)
                        val httpUrl = if (pixivMatch == null) resolveHttpUrl(href) else null
                        when {
                            pixivMatch != null -> {
                                val (type, id) = pixivMatch.destructured
                                builder.pushLink(
                                    LinkAnnotation.Clickable(
                                        tag = "$type:$id",
                                        styles = linkStyles,
                                        linkInteractionListener = { onLinkClick("$type:$id") },
                                    ),
                                )
                                node.childNodes().forEach { visit(it, insideLink = true) }
                                builder.pop()
                            }
                            httpUrl != null -> {
                                builder.pushLink(buildUrlLink(httpUrl))
                                node.childNodes().forEach { visit(it, insideLink = true) }
                                builder.pop()
                            }
                            else -> node.childNodes().forEach { visit(it, insideLink) }
                        }
                    }
                    "p", "div", "li", "blockquote", "pre", "section", "article",
                    "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "dl", "table",
                    -> {
                        appendBreak()
                        node.childNodes().forEach { visit(it, insideLink) }
                        appendBreak()
                    }
                    else -> node.childNodes().forEach { visit(it, insideLink) } // 未知行内标签：透传文本
                }
            }
        }
    }

    visit(Jsoup.parseBodyFragment(html).body())
    return builder.toAnnotatedString()
}

/** 将 Pixiv 简介 HTML 转为保留换行的干净纯文本供翻译接口使用。 */
actual fun extractPlainTextFromCaptionHtml(html: String): String {
    if (html.isBlank()) return ""
    val normalized = html
        .replace(Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("""</p\s*>""", RegexOption.IGNORE_CASE), "\n")
    val doc = Jsoup.parseBodyFragment(normalized)
    doc.outputSettings().prettyPrint(false)
    return doc.text().replace(Regex("""\n{3,}"""), "\n\n").trim()
}
