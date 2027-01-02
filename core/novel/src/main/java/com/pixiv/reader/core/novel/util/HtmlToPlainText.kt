package com.pixiv.reader.core.novel.util

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

private val HORIZONTAL_SPACES = Regex("[\\t ]+")
private val LINE_EDGES = Regex(" *\\n *")
private val BLANK_LINES = Regex("\\n{3,}")

fun htmlToPlainText(html: String): String {
    if (html.isBlank()) return ""
    return buildString { appendStructuredText(Jsoup.parse(html).body(), this) }
        .replace(HORIZONTAL_SPACES, " ")
        .replace(LINE_EDGES, "\n")
        .replace(BLANK_LINES, "\n\n")
        .trim()
}

private val BLOCK_TAGS = setOf(
    "p", "div", "li", "blockquote", "pre", "section", "article", "figure",
    "h1", "h2", "h3", "h4", "h5", "h6", "ul", "ol", "header", "footer", "main",
)

/** 简介和正文共用换行边界，保留空行供各自的分段规则处理。 */
internal fun appendStructuredText(node: Node, sb: StringBuilder, onInline: ((Element) -> Unit)? = null) {
    when (node) {
        is TextNode -> sb.append(node.text())
        is Element -> {
            val tag = node.tagName()
            if (tag == "script" || tag == "style" || tag == "noscript" || tag == "head" || tag == "iframe") {
                return
            }
            if (tag == "br") {
                if (sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
                return
            }
            if (tag == "img" || tag == "hr") {
                onInline?.invoke(node)
                return
            }
            val isBlock = tag in BLOCK_TAGS
            if (isBlock && sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
            node.childNodes().forEach { appendStructuredText(it, sb, onInline) }
            if (isBlock && sb.isNotEmpty() && sb.last() != '\n') sb.append('\n')
        }
    }
}
