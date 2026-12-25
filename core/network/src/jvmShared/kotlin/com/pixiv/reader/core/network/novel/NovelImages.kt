package com.pixiv.reader.core.network.novel

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pixiv.api.model.Illust
import com.pixiv.api.model.WebEmbeddedImage
import com.pixiv.api.model.WebIllust
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.parser.NovelParser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal fun parseOnlineNovel(html: String, uploaded: Map<String, WebEmbeddedImage?>?): NovelDocument {
    val urls = extractHtmlEmbeddedImages(html).toMutableMap()
    // 匿名接口的有效值优先，受限或已删除的图片保留 HTML 候选或正文标记。
    uploaded?.forEach { (file, info) ->
        bestEmbeddedImageUrl({ info?.urls?.get(it) }, info?.url)?.let { urls["uploadedimage:$file"] = it }
    }
    return NovelParser.parse(html, urls)
}

internal suspend fun <T> optionalNovelImage(block: suspend () -> T): T? = try {
    block()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    currentCoroutineContext().ensureActive()
    null
}

internal suspend fun resolvePixivImages(
    document: NovelDocument,
    web: suspend (Long) -> WebIllust?,
    detail: suspend (Long) -> Illust?,
): NovelDocument {
    // 只在本章内去重。多页插画共用一次详情查询，失败也占位，不能用后面的图片补位。
    val details = mutableMapOf<Long, Illust?>()
    val urls = mutableMapOf<String, String?>()
    for (block in document.blocks) {
        if (block !is NovelBlock.Image || !block.url.startsWith("pixivimage:") || block.url in urls) continue
        currentCoroutineContext().ensureActive()
        val ref = block.url.removePrefix("pixivimage:")
        val id = ref.substringBefore('-').toLongOrNull() ?: continue
        val page = ref.substringAfter('-', "1").toIntOrNull()?.coerceAtLeast(1) ?: continue
        val public = if (page == 1) web(id)?.urls else null
        val url = public?.get("regular")?.takeIf(String::isNotBlank)
            ?: public?.get("original")?.takeIf(String::isNotBlank)
        if (url != null) {
            urls[block.url] = url
            continue
        }
        if (id !in details) details[id] = detail(id)
        val illust = details[id]
        if (illust == null) {
            urls[block.url] = null
            continue
        }
        val images = illust.meta_pages?.getOrNull(page - 1)?.image_urls
        urls[block.url] = if (page > 1) {
            images?.large?.takeIf(String::isNotBlank) ?: images?.original?.takeIf(String::isNotBlank)
                ?: images?.medium?.takeIf(String::isNotBlank)
        } else {
            illust.image_urls?.large?.takeIf(String::isNotBlank)
                ?: illust.meta_single_page?.original_image_url?.takeIf(String::isNotBlank)
                ?: images?.original?.takeIf(String::isNotBlank)
                ?: illust.image_urls?.medium?.takeIf(String::isNotBlank)
        }
    }
    if (urls.values.none { it != null }) return document
    return document.copy(blocks = document.blocks.map { block ->
        if (block is NovelBlock.Image) urls[block.url]?.let { block.copy(url = it) } ?: block else block
    })
}

private fun JsonObject.optStringOrNull(key: String) =
    get(key)?.takeIf { it.isJsonPrimitive }?.asString?.takeIf { it.isNotEmpty() }

internal fun extractHtmlEmbeddedImages(html: String): Map<String, String> {
    if (html.isBlank()) return emptyMap()
    return runCatching {
        val novelJson = extractNovelJson(html) ?: return emptyMap()
        val root = JsonParser.parseString(novelJson).asJsonObject
        extractUploadedImages(root.get("images"))
    }.getOrDefault(emptyMap())
}

/** 兼容 images 为空数组/对象两种结构；URL 优先级 1200x1200 > 480mw > 240mw > original > url。 */
private fun extractUploadedImages(element: JsonElement?): Map<String, String> {
    if (element == null) return emptyMap()
    val entries: List<Pair<String, JsonObject>> = when {
        element.isJsonObject -> element.asJsonObject.entrySet().mapNotNull { (k, v) ->
            (v as? JsonObject)?.let { k to it }
        }
        element.isJsonArray -> element.asJsonArray.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            val id = obj.optStringOrNull("novelImageId") ?: obj.optStringOrNull("id") ?: return@mapNotNull null
            id to obj
        }
        else -> emptyList()
    }
    val result = mutableMapOf<String, String>()
    entries.forEach { (id, info) ->
        val urls = info.get("urls")?.takeIf { it.isJsonObject }?.asJsonObject
        val url = bestEmbeddedImageUrl({ urls?.optStringOrNull(it) }, info.optStringOrNull("url"))
        if (url != null) result["uploadedimage:$id"] = url
    }
    return result
}

private val EMBEDDED_IMAGE_KEYS = arrayOf("1200x1200", "480mw", "240mw", "original")

private inline fun bestEmbeddedImageUrl(lookup: (String) -> String?, fallback: String?): String? =
    EMBEDDED_IMAGE_KEYS.firstNotNullOfOrNull { lookup(it)?.takeIf(String::isNotBlank) }
        ?: fallback?.takeIf(String::isNotBlank)

private val NOVEL_KEY = Regex("""(?:\bnovel|"novel"|'novel')\s*:\s*\{""")

// 正文可能含转义引号和花括号，只累计字符串外的括号。
internal fun extractNovelJson(html: String): String? {
    val define = html.indexOf("Object.defineProperty(window")
    val key = if (define < 0) -1 else html.indexOfAny(listOf("'pixiv'", "\"pixiv\""), define)
    val anchor = if (key >= 0) key else html.indexOf("window.pixiv")
    if (anchor < 0) return null
    val start = NOVEL_KEY.find(html, anchor)?.range?.last ?: return null
    var i = start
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
