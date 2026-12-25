package com.pixiv.reader.core.network.search

import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pixiv.reader.core.common.parse.PixivLinkType
import com.pixiv.reader.core.common.parse.PixivUrlParser

data class SauceNaoSearchResult(
    val matches: List<SauceNaoMatch>,
    val shortRemaining: Int?,
    val longRemaining: Int?,
)

class SauceNaoApiException(
    val status: Int,
    override val message: String,
) : Exception(message)

object SauceNaoParser {

    fun parse(json: String): SauceNaoSearchResult {
        val root = JsonParser.parseString(json).asJsonObject
        val header = root.get("header")?.takeIf { it.isJsonObject }?.asJsonObject
        val status = header?.get("status")?.asIntOrNull() ?: 0
        if (status < 0) {
            val msg = header?.get("message")?.asStringOrNull().orEmpty()
            throw SauceNaoApiException(status, msg)
        }
        val shortRemaining = header?.get("short_remaining")?.asIntOrNull()
        val longRemaining = header?.get("long_remaining")?.asIntOrNull()

        val rawResults = root.get("results")?.takeIf { it.isJsonArray }?.asJsonArray
        val matches = buildList {
            if (rawResults != null) {
                for (elem in rawResults) {
                    if (!elem.isJsonObject) continue
                    parseResultItem(elem.asJsonObject)?.let(::add)
                }
            }
        }.sortedByDescending { it.similarity }

        return SauceNaoSearchResult(
            matches = matches,
            shortRemaining = shortRemaining,
            longRemaining = longRemaining,
        )
    }

    private fun parseResultItem(obj: JsonObject): SauceNaoMatch? {
        val itemHeader = obj.get("header")?.takeIf { it.isJsonObject }?.asJsonObject ?: return null
        val data = obj.get("data")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
        val similarity = itemHeader.get("similarity")?.asDoubleOrNull() ?: return null
        val thumbnail = itemHeader.get("thumbnail")?.asStringOrNull()?.takeIf { it.isNotBlank() }
        val indexName = cleanIndexName(itemHeader.get("index_name")?.asStringOrNull().orEmpty())

        val extUrls = buildList {
            val arr = data.get("ext_urls")
            if (arr != null && arr.isJsonArray) {
                for (u in arr.asJsonArray) {
                    u.asStringOrNull()?.takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }

        val directPixivId = data.get("pixiv_id")?.asLongOrNull()?.takeIf { it > 0L }
        val fallbackPixivId = if (directPixivId == null) {
            extUrls.firstNotNullOfOrNull { url ->
                PixivUrlParser.parse(url)?.takeIf { it.type == PixivLinkType.ILLUST }?.id
            }
        } else {
            null
        }
        val memberId = data.get("member_id")?.asLongOrNull()?.takeIf { it > 0L }
            ?: extUrls.firstNotNullOfOrNull { url ->
                PixivUrlParser.parse(url)?.takeIf { it.type == PixivLinkType.USER }?.id
            }

        val title = firstNonBlank(
            data.get("title")?.asStringOrNull(),
            data.get("jp_name")?.asStringOrNull(),
            data.get("eng_name")?.asStringOrNull(),
            data.get("source")?.asStringOrNull(),
            data.get("material")?.asStringOrNull(),
        )
        val author = firstNonBlank(
            data.get("member_name")?.asStringOrNull(),
            data.get("author_name")?.asStringOrNull(),
            data.get("creator")?.asCreatorString(),
        )

        return SauceNaoMatch(
            similarity = similarity,
            thumbnailUrl = thumbnail,
            indexName = indexName,
            title = title,
            authorName = author,
            pixivId = directPixivId ?: fallbackPixivId,
            memberId = memberId,
            externalUrls = extUrls,
        )
    }

    /** SauceNAO index_name 形如 "Index #5: Pixiv Images - 12345_p0.jpg"，仅保留可读来源名。 */
    internal fun cleanIndexName(raw: String): String {
        val afterColon = raw.substringAfter(":", raw).trim()
        return afterColon.substringBefore(" - ").trim().ifBlank { raw.trim() }
    }

    private fun firstNonBlank(vararg values: String?): String? =
        values.firstOrNull { !it.isNullOrBlank() }?.trim()

    private fun JsonElement.asStringOrNull(): String? =
        if (isJsonPrimitive) runCatching { asString }.getOrNull() else null

    private fun JsonElement.asIntOrNull(): Int? =
        if (isJsonPrimitive) runCatching { asInt }.getOrNull() else null

    private fun JsonElement.asLongOrNull(): Long? =
        if (isJsonPrimitive) runCatching { asLong }.getOrNull() else null

    private fun JsonElement.asDoubleOrNull(): Double? =
        if (isJsonPrimitive) runCatching { asDouble }.getOrNull() else null

    private fun JsonElement.asCreatorString(): String? = when {
        isJsonPrimitive -> asStringOrNull()
        isJsonArray -> asJsonArray.mapNotNull { it.asStringOrNull()?.takeIf(String::isNotBlank) }
            .joinToString(", ")
            .takeIf { it.isNotBlank() }
        else -> null
    }
}
