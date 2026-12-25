package com.pixiv.reader.desktop.network

import com.google.gson.JsonObject
import com.pixiv.reader.core.novel.codec.NovelDocumentCodec
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.parser.EpubNovelParser
import com.pixiv.reader.core.novel.parser.MarkdownNovelParser
import com.pixiv.reader.core.novel.parser.NovelParser
import com.pixiv.reader.core.novel.parser.TxtNovelParser
import com.pixiv.reader.core.novel.util.ChineseScriptConverter
import com.pixiv.reader.shared.Book
import com.pixiv.reader.shared.BookSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.parser.Parser
import java.io.File
import java.util.zip.ZipFile

private const val TEXT_LIMIT = 32 * 1024 * 1024

internal class DesktopBooks(private val connection: DesktopConnection) : BookSource {
    private val clients = connection.clients
    private class CachedBook(val book: Book, val web: RequestLifetime?)
    private val recent = LinkedHashMap<Long, CachedBook>(4, 0.75f, true)

    override suspend fun read(id: Long, source: String, conversion: Int): Book {
        if (source.isNotEmpty()) return withContext(Dispatchers.IO) {
            check(connection.currentAccount())
            convert(local(File(source)) { ensureActive() }, conversion).also { check(connection.currentAccount()) }
        }
        return connection.request {
            require(id > 0)
            val cached = synchronized(recent) { recent[id]?.takeUnless { it.web?.active == false } }
            val chapter = cached ?: withContext(Dispatchers.IO) { online(id) }.also {
                connection.requireCurrent()
                if (it.web?.active != false) synchronized(recent) {
                    recent[id] = it
                    while (recent.size > 4) recent.remove(recent.keys.first())
                }
            }
            val book = withContext(Dispatchers.IO) { convert(chapter.book, conversion) }
            check(chapter.web?.active != false)
            book
        }
    }

    private suspend fun convert(book: Book, conversion: Int): Book {
        check(book.document.blocks.isNotEmpty())
        if (conversion !in 1..2) return book
        fun convert(text: String) = if (conversion == 1) ChineseScriptConverter.toTraditional(text)
            else ChineseScriptConverter.toSimplified(text)
        // 保留原文与字符区间，字号、简繁和分栏变化仅影响展示。
        val blocks = book.document.blocks.map {
            currentCoroutineContext().ensureActive()
            when (it) {
                is NovelBlock.Paragraph -> it.copy(text = convert(it.text))
                is NovelBlock.Heading -> it.copy(text = convert(it.text))
                is NovelBlock.Quote -> it.copy(text = convert(it.text))
                else -> it
            }
        }
        return book.copy(document = book.document.copy(blocks = blocks))
    }

    private fun local(file: File, checkActive: () -> Unit): Book {
        require(file.isFile)
        fun text(): String {
            require(file.length() <= TEXT_LIMIT)
            val bytes = file.inputStream().use { it.readNBytes(TEXT_LIMIT + 1) }
            require(bytes.size <= TEXT_LIMIT)
            return bytes.decodeToString().removePrefix("\uFEFF")
        }
        val document = when (file.extension.lowercase()) {
            "epub" -> EpubNovelParser.parse(file, TEXT_LIMIT.toLong(), checkActive)
            "md", "markdown" -> MarkdownNovelParser.parse(text(), imagesAsText = true)
            "txt" -> TxtNovelParser.parse(text())
            "html", "htm" -> NovelParser.parse(text())
            "pixiv" -> NovelDocumentCodec.decode(text())
            "docx" -> ZipFile(file).use { zip ->
                val entry = requireNotNull(zip.getEntry("word/document.xml"))
                val bytes = zip.getInputStream(entry).use { it.readNBytes(TEXT_LIMIT + 1) }
                require(bytes.size <= TEXT_LIMIT)
                val xml = Jsoup.parse(bytes.decodeToString(), "", Parser.xmlParser())
                TxtNovelParser.parse(xml.getElementsByTag("w:p").joinToString("\n") { element ->
                    checkActive()
                    element.getElementsByTag("w:t").joinToString("") { it.wholeText() }
                })
            }
            else -> throw IllegalArgumentException("Unsupported document")
        }
        return Book(file.nameWithoutExtension, "", requireNotNull(document))
    }

    private suspend fun online(novelId: Long): CachedBook {
        val detail = clients.appApi.getNovel(novelId).novel
        val html = clients.appApi.getNovelHtml(novelId).use { body ->
            val bytes = body.byteStream().readNBytes(TEXT_LIMIT + 1)
            require(bytes.size <= TEXT_LIMIT)
            bytes.decodeToString()
        }
        val imageUrls = extractHtmlEmbeddedImages(html).toMutableMap()
        val site = connection.web
        val uploaded = html.contains("[uploadedimage:")
        if (uploaded) {
            val data = site.request { optional { api.getNovelWeb(novelId).body } }
            data?.textEmbeddedImages?.forEach { (file, info) ->
                bestEmbeddedImageUrl({ info?.urls?.get(it) }, info?.url)?.takeIf(String::isNotBlank)?.let {
                    imageUrls["uploadedimage:$file"] = it
                }
            }
        }
        val parsed = NovelParser.parse(html, imageUrls)
        val embedded = parsed.blocks.any { it is NovelBlock.Image && it.url.startsWith("pixivimage:") }
        val document = if (embedded) site.request { resolvePixivImages(parsed) } else parsed
        val book = Book(detail?.title.orEmpty(), detail?.user?.name.orEmpty(), document,
            detail?.series?.id, detail?.image_urls?.medium, detail?.work())
        // 只有使用过网页接口的插图解析结果随 Pixiv Cookie 失效，纯文本章节继续复用。
        return CachedBook(book, site.lifetime.takeIf { uploaded || embedded })
    }

    private suspend fun <T> optional(block: suspend () -> T): T? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    /**
     * 解析策略两级：匿名 `ajax/illust`（公开作品）→ urls 为空或失败时回退 app-api
     * `/v1/illust/detail`（实测匿名接口对 R18 作品返回 urls=null，登录态可拿）。
     * 解析失败保留原标记，由阅读器显示占位。
     */
    private suspend fun DesktopConnection.WebSession.resolvePixivImages(document: NovelDocument): NovelDocument {
        val pending = document.blocks
            .filterIsInstance<NovelBlock.Image>()
            .filter { it.url.startsWith("pixivimage:") }
        if (pending.isEmpty()) return document
        val resolved = mutableMapOf<String, String>()
        for (img in pending) {
            val ref = img.url.removePrefix("pixivimage:")
            val id = ref.substringBefore('-').toLongOrNull() ?: continue
            val page = ref.substringAfter('-', "1").toIntOrNull()?.coerceAtLeast(1) ?: continue
            val url = resolveIllustImageUrl(id, page - 1)
            if (url != null) {
                resolved[img.url] = url
            }
        }
        if (resolved.isEmpty()) return document
        val newBlocks = document.blocks.map { block ->
            if (block is NovelBlock.Image) {
                resolved[block.url]?.let { block.copy(url = it) } ?: block
            } else {
                block
            }
        }
        return NovelDocument(blocks = newBlocks, fullText = document.fullText, textLength = document.textLength)
    }

    private suspend fun DesktopConnection.WebSession.resolveIllustImageUrl(illustId: Long, pageIndex: Int): String? {
        if (pageIndex > 0) {
            val pages = optional { clients.appApi.getIllust(illustId).illust?.meta_pages }

            val urls = pages?.getOrNull(pageIndex)?.image_urls ?: return null
            return urls.large ?: urls.original ?: urls.medium
        }
        // 1) 匿名网页接口（公开作品）
        optional { api.getWebIllust(illustId).body }?.let { body ->
            body.urls?.get("regular")?.takeIf { it.isNotBlank() }?.let {
                return it
            }
            body.urls?.get("original")?.takeIf { it.isNotBlank() }?.let {
                return it
            }
        }
        // 2) app-api（OAuth token）：R18 等受限作品兜底
        optional { clients.appApi.getIllust(illustId) }?.illust?.let { ill ->
            // 大图（master1200，与网页 regular 同级）优先，原图/中图兜底
            ill.image_urls?.large?.takeIf { it.isNotBlank() }?.let {
                return it
            }
            ill.meta_single_page?.original_image_url?.takeIf { it.isNotBlank() }?.let {
                return it
            }
            ill.meta_pages?.firstOrNull()?.image_urls?.original?.takeIf { it.isNotBlank() }?.let {
                return it
            }
            ill.image_urls?.medium?.takeIf { it.isNotBlank() }?.let {
                return it
            }
        }
        return null
    }
}

private fun JsonObject.optStringOrNull(key: String) =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotEmpty() }

internal fun extractHtmlEmbeddedImages(html: String): Map<String, String> {
    if (html.isBlank()) return emptyMap()
    return runCatching {
        val novelJson = extractNovelJson(html) ?: return emptyMap()
        val root = com.google.gson.JsonParser.parseString(novelJson).asJsonObject
        extractUploadedImages(root.get("images"))
    }.getOrDefault(emptyMap())
}

/** 兼容 images 为空数组/对象两种结构；URL 优先级 1200x1200 > 480mw > 240mw > original > url。 */
private fun extractUploadedImages(element: com.google.gson.JsonElement?): Map<String, String> {
    if (element == null) return emptyMap()
    val entries: List<Pair<String, com.google.gson.JsonObject>> = when {
        element.isJsonObject -> element.asJsonObject.entrySet().mapNotNull { (k, v) ->
            (v as? com.google.gson.JsonObject)?.let { k to it }
        }
        element.isJsonArray -> element.asJsonArray.mapNotNull { el ->
            val obj = el as? com.google.gson.JsonObject ?: return@mapNotNull null
            val id = obj.optStringOrNull("novelImageId") ?: obj.optStringOrNull("id") ?: return@mapNotNull null
            id to obj
        }
        else -> emptyList()
    }
    val result = mutableMapOf<String, String>()
    entries.forEach { (id, info) ->
        val urls = info.get("urls")?.takeIf { it.isJsonObject }?.asJsonObject
        val url = bestEmbeddedImageUrl({ urls?.optStringOrNull(it) }, info.optStringOrNull("url"))
        if (!url.isNullOrBlank()) result["uploadedimage:$id"] = url
    }
    return result
}

private val EMBEDDED_IMAGE_KEYS = arrayOf("1200x1200", "480mw", "240mw", "original")

private inline fun bestEmbeddedImageUrl(lookup: (String) -> String?, fallback: String?): String? =
    EMBEDDED_IMAGE_KEYS.firstNotNullOfOrNull(lookup) ?: fallback

/**
 * 定位 pixiv 全局对象中的 `novel:` 并做字符串感知的成对括号匹配（正文 text 可能含未转义的
 * `{`/`}`，不能直接数括号）。兼容 defineProperty 与直接赋值两种内嵌形式。
 */
internal fun extractNovelJson(html: String): String? {
    var anchor = -1
    val defIdx = html.indexOf("Object.defineProperty(window")
    if (defIdx >= 0) {
        val key = html.indexOf("'pixiv'", defIdx)
        if (key >= 0) anchor = html.indexOf("novel:", key)
    }
    if (anchor < 0) {
        val pixivIdx = html.indexOf("window.pixiv")
        if (pixivIdx >= 0) anchor = html.indexOf("novel:", pixivIdx)
    }
    if (anchor < 0) return null
    var i = anchor + "novel:".length
    while (i < html.length && html[i] != '{') i++
    if (i >= html.length) return null
    val start = i
    var depth = 0
    var inString = false
    while (i < html.length) {
        val c = html[i]
        if (inString) {
            if (c == '\\') {
                i++ // 跳过转义字符本身
            } else if (c == '"') {
                inString = false
            }
        } else {
            when (c) {
                '"' -> inString = true
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return html.substring(start, i + 1)
                }
            }
        }
        i++
    }
    return null
}
