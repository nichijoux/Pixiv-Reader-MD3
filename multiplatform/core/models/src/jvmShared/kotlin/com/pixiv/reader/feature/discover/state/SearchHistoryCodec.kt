package com.pixiv.reader.feature.discover.state

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser

fun decodeSearchHistory(
    raw: String?,
    gson: Gson,
    desktopType: ((String) -> SearchType?)? = null,
): List<SavedSearch> {
    val entries = runCatching { JsonParser.parseString(raw ?: return emptyList()).asJsonArray }
        .getOrNull() ?: return emptyList()
    return entries.asSequence().mapNotNull { entry ->
        runCatching {
            val obj = entry.asJsonObject
            fun text(key: String) = obj.get(key)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
            val keyword = text(if (desktopType == null) "keyword" else "text")
                ?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val type = if (desktopType == null) {
                SearchType.entries.find { it.name == text("type") } ?: SearchType.ILLUST
            } else desktopType(text("feed") ?: return@mapNotNull null) ?: return@mapNotNull null
            val filters = obj.get("filters")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
            fun value(key: String) = filters.get(key)?.takeIf { it.isJsonPrimitive }?.asString
            val ai = value("aiType")
            val r18 = value("r18Mode")
            val defaults = SearchFilters()
            val restored = gson.fromJson(filters, SearchFilters::class.java).copy(
                sort = value("sort") ?: defaults.sort,
                searchTarget = value("searchTarget") ?: defaults.searchTarget,
                aiType = AiFilter.entries.find { it.name == ai } ?: AiFilter.fromWire(ai?.toIntOrNull() ?: 0),
                r18Mode = R18Filter.entries.find { it.name == r18 } ?: R18Filter.fromWire(r18?.toIntOrNull() ?: 0),
            )
            savedSearch(keyword, type, restored, relative = durationRange(restored.durationBucket) != null)
        }.getOrNull()
    }.distinct().take(SAVED_SEARCH_LIMIT).toList()
}
