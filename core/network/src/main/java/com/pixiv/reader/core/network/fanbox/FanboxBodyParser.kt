package com.pixiv.reader.core.network.fanbox

import com.pixiv.api.model.FanboxEmbed
import com.pixiv.api.model.FanboxPost
import com.pixiv.api.model.FanboxPostBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.jsoup.Jsoup

/** 解析 FANBOX 帖子正文为渲染段列表；无正文（未赞助受限帖或兜底缺 body）返回空列表。 */
fun parseFanboxBody(post: FanboxPost?): List<FanboxSection> {
    if (post == null || post.isRestricted) return emptyList()
    val body = post.body ?: return emptyList()
    val sections = mutableListOf<FanboxSection>()
    when (post.type) {
        POST_TYPE_ARTICLE -> parseArticleBody(body, sections)
        POST_TYPE_IMAGE -> {
            appendTextParagraph(body.text, sections)
            body.images.orEmpty().filterNotNull().forEach { img ->
                sections.appendImage(img.originalUrl, img.thumbnailUrl, img.width, img.height)
            }
        }
        POST_TYPE_FILE -> {
            appendTextParagraph(body.text, sections)
            body.files.orEmpty().filterNotNull().forEach { f ->
                sections += FanboxSection.File(f.name, f.size, f.url)
            }
        }
        POST_TYPE_VIDEO -> appendTextParagraph(body.text, sections)
        POST_TYPE_ENTRY -> parseEntryHtml(body.html, sections)
        else -> {
            if (body.blocks != null) parseArticleBody(body, sections) else appendTextParagraph(body.text, sections)
        }
    }
    return sections
}

private fun parseArticleBody(body: FanboxPostBody, out: MutableList<FanboxSection>) {
    val imageMap = body.imageMap.orEmpty()
    val fileMap = body.fileMap.orEmpty()
    val embedMap = body.embedMap.orEmpty()
    val urlEmbedMap = body.urlEmbedMap.orEmpty()
    body.blocks.orEmpty().filterNotNull().forEach { block ->
        when (block.type) {
            BLOCK_TYPE_PARAGRAPH -> out += FanboxSection.Paragraph(
                text = block.text.orEmpty(),
                links = block.links.orEmpty().filterNotNull().map { FanboxSpan(it.offset, it.length, it.url) },
                boldSpans = block.styles.orEmpty().filterNotNull().filter { it.type == STYLE_BOLD }.map { FanboxSpan(it.offset, it.length) },
            )
            BLOCK_TYPE_HEADER -> out += FanboxSection.Header(block.text.orEmpty())
            BLOCK_TYPE_IMAGE -> imageMap[block.imageId]?.let { img ->
                out.appendImage(img.originalUrl, img.thumbnailUrl, img.width, img.height)
            }
            BLOCK_TYPE_FILE -> fileMap[block.fileId]?.let { f ->
                out += FanboxSection.File(f.name, f.size, f.url)
            }
            BLOCK_TYPE_EMBED -> embedMap[block.embedId]?.let { embed ->
                out += FanboxSection.Embed(
                    label = embed.serviceProvider.orEmpty().ifEmpty { BLOCK_TYPE_EMBED },
                    url = buildEmbedUrl(embed),
                )
            }
            BLOCK_TYPE_URL_EMBED -> urlEmbedMap[block.urlEmbedId]?.let { ue ->
                out += FanboxSection.Embed(label = ue.host ?: ue.type, url = ue.url)
            }
        }
    }
}

private fun parseEntryHtml(html: String?, out: MutableList<FanboxSection>) {
    if (html.isNullOrBlank()) return
    val doc = runCatching { Jsoup.parse(html) }.getOrNull() ?: return
    doc.body().select("p, h1, h2, h3, h4, h5, h6, img, br + span").forEach { element ->
        when (element.tagName()) {
            "img" -> {
                val src = element.attr("abs:src").ifEmpty { element.attr("src") }
                out.appendImage(src, src, 0, 0)
            }
            else -> element.text().takeIf { it.isNotBlank() }?.let { out += FanboxSection.Paragraph(it) }
        }
    }
    // 未命中块级元素时退化为纯文本，避免整段正文丢失
    if (out.isEmpty()) {
        doc.body().text().takeIf { it.isNotBlank() }?.let { out += FanboxSection.Paragraph(it) }
    }
}

private fun MutableList<FanboxSection>.appendImage(original: String?, thumb: String?, width: Int, height: Int) {
    fun safeImage(raw: String?): String? {
        val url = raw?.toHttpUrlOrNull() ?: return null
        return raw.takeIf {
            url.isHttps && url.port == 443 && url.username.isEmpty() && url.password.isEmpty() &&
                (url.host.endsWith(".fanbox.cc") || url.host.endsWith(".pximg.net") || url.host.endsWith(".pixiv.net"))
        }
    }
    val full = safeImage(original)
    val small = if (original == thumb) full else safeImage(thumb)
    if (full != null || small != null) add(FanboxSection.Image(full, small, width, height))
}

private fun appendTextParagraph(text: String?, out: MutableList<FanboxSection>) {
    if (!text.isNullOrBlank()) out += FanboxSection.Paragraph(text)
}

private fun buildEmbedUrl(embed: FanboxEmbed): String? {
    val contentId = embed.contentId ?: return null
    return when (embed.serviceProvider) {
        "twitter" -> "https://twitter.com/i/web/status/$contentId"
        "youtube" -> "https://www.youtube.com/watch?v=$contentId"
        else -> null
    }
}

private const val POST_TYPE_ARTICLE = "article"
private const val POST_TYPE_IMAGE = "image"
private const val POST_TYPE_FILE = "file"
private const val POST_TYPE_VIDEO = "video"
private const val POST_TYPE_ENTRY = "entry"

private const val BLOCK_TYPE_PARAGRAPH = "p"
private const val BLOCK_TYPE_HEADER = "header"
private const val BLOCK_TYPE_IMAGE = "image"
private const val BLOCK_TYPE_FILE = "file"
private const val BLOCK_TYPE_EMBED = "embed"
private const val BLOCK_TYPE_URL_EMBED = "url_embed"

private const val STYLE_BOLD = "bold"
