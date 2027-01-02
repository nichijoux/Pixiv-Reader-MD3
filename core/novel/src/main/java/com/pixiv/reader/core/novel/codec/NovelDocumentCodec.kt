package com.pixiv.reader.core.novel.codec

import com.google.gson.Strictness
import com.google.gson.stream.JsonReader
import com.google.gson.stream.JsonToken
import com.google.gson.stream.JsonWriter
import com.pixiv.reader.core.novel.model.NovelBlock
import com.pixiv.reader.core.novel.model.NovelDocument
import com.pixiv.reader.core.novel.model.assignCharRanges
import java.io.StringReader
import java.io.StringWriter
import org.json.JSONArray
import org.json.JSONObject

/** 导出断点保留正文和图片 URL，字符区间在恢复时按原文重建。 */
object NovelDocumentCodec {

    /** 块类型编码：`p` 段落 / `h` 标题(带 level) / `q` 引用 / `i` 图片(带 url/caption) / `s` 分隔线。 */
    fun encode(document: NovelDocument): String {
        val target = StringWriter(document.fullText.length)
        JsonWriter(target).use { json ->
            json.beginObject()
            json.name("textLength").value(document.textLength.toLong())
            json.name("fullText").value(document.fullText)
            json.name("blocks").beginArray()
            for (block in document.blocks) {
                json.beginObject().name("type")
                when (block) {
                    is NovelBlock.Paragraph -> json.value("p").name("text").value(block.text)
                    is NovelBlock.Heading -> json.value("h").name("text").value(block.text)
                        .name("level").value(block.level.toLong())
                    is NovelBlock.Quote -> json.value("q").name("text").value(block.text)
                    is NovelBlock.Image -> {
                        json.value("i").name("url").value(block.url)
                        if (!block.caption.isNullOrBlank()) json.name("caption").value(block.caption)
                    }
                    is NovelBlock.Separator -> json.value("s").name("symbol").value(block.symbol)
                }
                json.endObject()
            }
            json.endArray().endObject()
        }
        return target.toString()
    }

    fun decode(json: String): NovelDocument? = decode(json, checkpoint = false)

    // 正常文档逐块恢复，避免为长篇正文保留整棵 JSON 树。断点损坏时仅重取受影响的章节。
    fun decode(json: String, checkpoint: Boolean): NovelDocument? = try {
        JsonReader(StringReader(json)).use { input ->
            input.strictness = Strictness.STRICT
            var text: String? = null
            var length: Int? = null
            var blocks: List<NovelBlock>? = null
            input.beginObject()
            while (input.hasNext()) when (input.nextName()) {
                "fullText" -> text = input.stringField(text)
                "textLength" -> {
                    require(length == null)
                    length = input.nextInt()
                }
                "blocks" -> {
                    require(blocks == null)
                    blocks = input.readBlocks()
                }
                else -> input.skipValue()
            }
            input.endObject()
            require(input.peek() == JsonToken.END_DOCUMENT)
            val fullText = text.orEmpty()
            NovelDocument(assignCharRanges(requireNotNull(blocks)), fullText, length ?: fullText.length)
        }
    } catch (_: Exception) {
        if (checkpoint) null else legacy(json)
    }

    private fun JsonReader.stringField(previous: String?): String {
        require(previous == null && peek() == JsonToken.STRING)
        return nextString()
    }

    private fun JsonReader.readBlocks(): List<NovelBlock> = buildList {
        beginArray()
        while (hasNext()) {
            var type: String? = null
            var text: String? = null
            var url: String? = null
            var caption: String? = null
            var symbol: String? = null
            var level: Int? = null
            beginObject()
            while (hasNext()) when (nextName()) {
                "type" -> type = stringField(type)
                "text" -> text = stringField(text)
                "url" -> url = stringField(url)
                "caption" -> caption = stringField(caption)
                "symbol" -> symbol = stringField(symbol)
                "level" -> {
                    require(level == null)
                    level = nextInt()
                }
                else -> skipValue()
            }
            endObject()
            if (type == "i") require(!url.isNullOrBlank())
            add(requireNotNull(block(type, text, url, caption, symbol, level)))
        }
        endArray()
    }

    // 独立的旧 .pixiv 保留 JSONObject 的缺省值和类型转换，允许跳过未知块。
    private fun legacy(json: String): NovelDocument? = runCatching {
        val root = JSONObject(json)
        val fullText = root.optString("fullText", "")
        val items = root.optJSONArray("blocks") ?: JSONArray()
        val blocks = (0 until items.length()).mapNotNull { index ->
            val item = items.getJSONObject(index)
            block(
                type = item.optString("type"), text = item.optString("text"),
                url = item.optString("url"), caption = item.optString("caption"),
                symbol = item.optString("symbol"), level = item.optInt("level", 2),
            )
        }
        NovelDocument(assignCharRanges(blocks), fullText, root.optInt("textLength", fullText.length))
    }.getOrNull()

    private fun block(
        type: String?, text: String?, url: String?, caption: String?, symbol: String?, level: Int?,
    ): NovelBlock? = when (type) {
        "p" -> NovelBlock.Paragraph(requireNotNull(text))
        "h" -> NovelBlock.Heading(requireNotNull(text), level ?: 2)
        "q" -> NovelBlock.Quote(requireNotNull(text))
        "i" -> NovelBlock.Image(requireNotNull(url), caption?.ifEmpty { null })
        "s" -> NovelBlock.Separator(requireNotNull(symbol))
        else -> null
    }
}
