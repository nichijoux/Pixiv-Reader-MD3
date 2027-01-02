package com.pixiv.reader.core.novel.parser

import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.util.appendStructuredText
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Pixiv `/webview/v2/novel?id=` 返回整页 HTML，正文结构随端版本变化，因此「多选择器回退 + 文本兜底」：
 * 候选容器内收集 `<p>`/`<h*>`/`<figure>`/`<hr>`/`<blockquote>` → 整页正文兜底 → `<script>` 内嵌 JSON 兜底。
 */
object NovelParser {

    /** 两个全角空格（与中文排版习惯一致） */
    const val PARAGRAPH_INDENT = "\u3000\u3000"

    const val MAX_PARAGRAPH_CHARS = 3000

    private val ROOT_SELECTORS = listOf(
        "div.novel-content",
        "div.novel-view",
        "div.novel-body",
        "#novel-body",
        "section.novel-body",
        "main",
        "article",
    )

    /**
     * 解析策略按优先级：候选容器 → 整页正文兜底 → `<script>` 内嵌 JSON 兜底，均无内容时返回 [NovelDocument.EMPTY]。
     * [imageUrls] 的 key 为 `uploadedimage:file` 标记，用于把正文标记解成 [NovelBlock.Image]。
     */
    fun parse(html: String, imageUrls: Map<String, String> = emptyMap()): NovelDocument {
        if (html.isBlank()) return NovelDocument.EMPTY
        val doc = Jsoup.parse(html)

        for (selector in ROOT_SELECTORS) {
            val root = doc.selectFirst(selector) ?: continue
            val blocks = tryExtract(root, imageUrls)
            if (blocks.isNotEmpty()) return buildDocument(blocks)
        }

        val bodyBlocks = tryExtract(doc.body(), imageUrls)
        if (bodyBlocks.isNotEmpty()) return buildDocument(bodyBlocks)

        val scriptBlocks = extractFromScripts(doc, imageUrls)
        if (scriptBlocks.isNotEmpty()) return buildDocument(scriptBlocks)

        return NovelDocument.EMPTY
    }

    private fun buildDocument(blocks: List<NovelBlock>): NovelDocument {
        if (blocks.none { it is NovelBlock.Paragraph && it.text.length > MAX_PARAGRAPH_CHARS }) {
            return NovelDocument.fromBlocks(blocks)
        }
        val safe = buildList(blocks.size) {
            for (block in blocks) {
                if (block !is NovelBlock.Paragraph || block.text.length <= MAX_PARAGRAPH_CHARS) {
                    add(block)
                    continue
                }
                val text = block.text
                var start = 0
                while (start < text.length) {
                    var end = start + minOf(MAX_PARAGRAPH_CHARS, text.length - start)
                    if (end < text.length) {
                        // 只在本段后半部找断句，避免无标点时每段都扫描到全文开头。
                        val middle = start + MAX_PARAGRAPH_CHARS / 2
                        var boundary = end - 1
                        while (boundary > middle && text[boundary] !in " \n。！？，、") boundary--
                        if (boundary > middle) end = boundary + 1
                        else if (text[end - 1].isHighSurrogate() && text[end].isLowSurrogate()) end--
                    }
                    add(NovelBlock.Paragraph(text.substring(start, end).trim()))
                    start = end
                }
            }
        }
        return NovelDocument.fromBlocks(safe)
    }

    private fun tryExtract(root: Element, imageUrls: Map<String, String>): List<NovelBlock> {
        val blocks = mutableListOf<NovelBlock>()

        // 直接子元素无 <p> 时再退到容器内所有结构标签（多嵌套兜底）
        val children = root.children()
        val direct = children.any { it.tagName() == "p" }
        val targets = if (direct) children else root.select(
            "p, h1, h2, h3, h4, h5, h6, figure, img, hr, blockquote, .novel-paragraph",
        )
        // 没有段落标签时，单独提取图片或分隔线会漏掉前后散落的正文。
        if (!direct && targets.all { it.tagName() == "img" || it.tagName() == "hr" }) {
            blocks.appendContent(root, imageUrls)
            return blocks
        }
        val extracted = if (direct) null else mutableMapOf<Element, NovelBlock>()
        for (el in targets) {
            val block = parseElement(el)
            if (block != null) {
                if (extracted != null && isCoveredByAncestor(el, block, extracted)) continue
                extracted?.set(el, block)
            }
            val images = if (el.childrenSize() > 0 && (direct || block is NovelBlock.Paragraph)) {
                el.getElementsByTag("img")
            } else emptyList()
            if (block is NovelBlock.Paragraph && images.isNotEmpty()) {
                blocks.appendContent(el, imageUrls, includeSeparators = false)
                continue
            }
            if (block is NovelBlock.Paragraph && '[' in block.text) blocks.appendParagraph(block.text, imageUrls)
            else if (block != null) blocks.add(block)
            // 直接子节点分支不会再次遍历图片。图组的首图已带上图注，不能重复添加。
            if (direct) {
                for (image in images) {
                    if (block is NovelBlock.Image && image === images.first()) continue
                    parseImage(image)?.let(blocks::add)
                }
            }
        }
        if (blocks.isEmpty()) blocks.appendContent(root, imageUrls)
        return blocks
    }

    private fun isCoveredByAncestor(
        el: Element,
        block: NovelBlock,
        extracted: Map<Element, NovelBlock>,
    ): Boolean {
        var ancestor = el.parent()
        while (ancestor != null) {
            val parentBlock = extracted[ancestor]
            if (parentBlock != null) {
                if (block is NovelBlock.Image) {
                    if (parentBlock is NovelBlock.Paragraph) return true
                    if (parentBlock is NovelBlock.Image && ancestor.selectFirst("img") === el) return true
                } else if (block !is NovelBlock.Separator) {
                    return true
                }
            }
            ancestor = ancestor.parent()
        }
        return false
    }

    private fun parseElement(el: Element): NovelBlock? {
        val tag = el.tagName()
        val paragraph = tag == "p" || el.hasClass("novel-paragraph")
        val heading = tag.length == 2 && tag[0] == 'h' && tag[1] in '1'..'6'
        if (!paragraph && !heading && tag != "blockquote") {
            when {
                tag == "hr" -> return NovelBlock.Separator()
                tag == "img" -> return parseImage(el)
                tag == "figure" || el.hasClass("novel-image") || el.hasClass("novel-figure") -> {
                    val image = el.selectFirst("img") ?: return null
                    val caption = cleanText(el.selectFirst("figcaption")?.text().orEmpty())
                    return parseImage(image, caption.ifBlank { image.attr("alt").trim() })
                }
            }
        }
        // Jsoup 的 text() 已处理实体、软换行及脚本节点，无需序列化并重新解析每个段落。
        val text = cleanText(el.text())
        if (text.isBlank()) return null
        return when {
            !paragraph && tag == "blockquote" -> NovelBlock.Quote(text)
            !paragraph && heading -> NovelBlock.Heading(text, tag[1].digitToInt())
            else -> NovelBlock.Paragraph(text)
        }
    }

    private fun parseImage(el: Element, caption: String = el.attr("alt")): NovelBlock.Image? {
        val url = el.absUrl("src").ifBlank { el.attr("src") }
        if (url.isBlank()) return null
        return NovelBlock.Image(url, caption.takeIf { it.isNotBlank() })
    }

    private fun MutableList<NovelBlock>.appendContent(
        root: Element, imageUrls: Map<String, String>, includeSeparators: Boolean = true,
    ) {
        val buffer = StringBuilder()
        fun flush() {
            if (buffer.isEmpty()) return
            appendLines(PARAGRAPH_BREAK.splitToSequence(buffer), imageUrls)
            buffer.clear()
        }
        appendStructuredText(root, buffer) { node ->
            val block = if (node.tagName() == "hr") {
                if (!includeSeparators) return@appendStructuredText
                NovelBlock.Separator()
            } else parseImage(node) ?: return@appendStructuredText
            flush()
            add(block)
        }
        flush()
    }

    private val SCRIPT_FIELDS = listOf("\"content\"", "\"text\"", "\"description\"", "\"body\"")
    private val LINE_BREAK = Regex("<br\\s*/?>", RegexOption.IGNORE_CASE)
    private val HTML_TAG = Regex("</?[a-zA-Z][^>]*>")
    private val SCRIPT_BREAK = Regex("\\n+")

    // 脚本内嵌的 JSON 可能包含几十万字，逐字符读取避免正则回溯溢栈。
    private fun extractFromScripts(
        doc: Document,
        imageUrls: Map<String, String>
    ): List<NovelBlock> {
        var primary = ""
        var fallback = ""
        for (script in doc.select("script")) {
            val raw = script.html()
            for (field in SCRIPT_FIELDS) {
                var searchFrom = 0
                while (true) {
                    val key = raw.indexOf(field, searchFrom)
                    if (key < 0) break
                    searchFrom = key + 1
                    val value = readJsonStringValue(raw, key + field.length) ?: continue
                    if (value.isBlank()) continue
                    if (field == "\"content\"" || field == "\"text\"") {
                        if (value.length > primary.length) primary = value
                    } else if (value.length >= 20 && value.length > fallback.length) {
                        fallback = value
                    }
                }
            }
        }
        val best = primary.ifEmpty { fallback }.ifEmpty { return emptyList() }
        val raw = best.replace(LINE_BREAK, "\n")
        // 末尾没有闭合标签时避免每个尖括号都向后查找到全文末尾。
        val end = raw.lastIndexOf('>') + 1
        val text = if (end == 0) raw else raw.substring(0, end).replace(HTML_TAG, "") + raw.substring(end)
        return buildList { appendLines(SCRIPT_BREAK.splitToSequence(text), imageUrls) }
    }

    private fun MutableList<NovelBlock>.appendLines(lines: Sequence<String>, imageUrls: Map<String, String>) {
        for (line in lines) {
            val text = cleanText(line)
            if (text.isNotEmpty()) appendParagraph(text, imageUrls)
        }
    }

    private val EMBEDDED_IMAGE_RE = Regex("\\[pixivimage:\\d+(?:-\\d+)?]|\\[uploadedimage:[^]]+]")

    private fun MutableList<NovelBlock>.appendParagraph(paragraph: String, imageUrls: Map<String, String>) {
        if ('[' !in paragraph) {
            add(NovelBlock.Paragraph(paragraph))
            return
        }
        var cursor = 0
        val end = paragraph.lastIndexOf(']') + 1
        for (m in EMBEDDED_IMAGE_RE.findAll(paragraph.substring(0, end))) {
            val before = paragraph.substring(cursor, m.range.first)
            if (before.isNotBlank()) add(NovelBlock.Paragraph(before.trim()))
            val content = m.value.removePrefix("[").removeSuffix("]")
            add(NovelBlock.Image(resolveEmbeddedUrl(content, imageUrls), null))
            cursor = m.range.last + 1
        }
        if (cursor < paragraph.length) {
            val rest = paragraph.substring(cursor)
            if (rest.isNotBlank()) add(NovelBlock.Paragraph(rest.trim()))
        }
    }

    /** 标记内容 → 图片 URL：优先完整标记内容，其次去掉前缀的纯文件名。 */
    private fun resolveEmbeddedUrl(content: String, imageUrls: Map<String, String>): String {
        imageUrls[content]?.let { return it }
        imageUrls[content.substringAfter(':', content)]?.let { return it }
        return content
    }

    /** 不依赖正则回溯，长文本（几十万字符）下安全。 */
    private fun readJsonStringValue(raw: String, keyEnd: Int): String? {
        var i = keyEnd
        // 跳过空白与冒号，定位值起始引号
        while (i < raw.length) {
            val c = raw[i]
            if (c == ':' || c == ' ' || c == '\t' || c == '\n' || c == '\r') {
                i++
                continue
            }
            break
        }
        if (i >= raw.length || raw[i] != '"') return null
        val sb = StringBuilder()
        i++
        while (i < raw.length) {
            when (val c = raw[i]) {
                '\\' -> {
                    if (i + 1 >= raw.length) return null
                    val next = raw[i + 1]
                    if (next == 'u') {
                        if (i + 5 >= raw.length) return null
                        sb.append(raw.substring(i + 2, i + 6).toIntOrNull(16)?.toChar() ?: next)
                        i += 6
                    } else {
                        sb.append(
                            when (next) {
                                'n' -> '\n'
                                'r' -> '\r'
                                't' -> '\t'
                                'b' -> '\b'
                                'f' -> '\u000C'
                                else -> next
                            },
                        )
                        i += 2
                    }
                }

                '"' -> return sb.toString()

                else -> {
                    sb.append(c)
                    i++
                }
            }
        }
        return null
    }

    private val WHITESPACE = Regex("\\s+")
    private val PARAGRAPH_BREAK = Regex("\\n{2,}")

    // 缩进由阅读器设置控制，首尾也要剔除全角空格。
    private fun cleanText(raw: String): String {
        val text = raw.trim()
        return if (text.any { it in '\t'..'\r' } || "  " in text) text.replace(WHITESPACE, " ") else text
    }
}
