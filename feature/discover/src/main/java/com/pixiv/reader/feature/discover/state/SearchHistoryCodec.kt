package com.pixiv.reader.feature.discover.state

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser

internal fun decodeSearchHistory(raw: String?, gson: Gson): List<SavedSearch> {
    val entries = runCatching { JsonParser.parseString(raw ?: return emptyList()).asJsonArray }
        .getOrNull() ?: return emptyList()
    return entries.mapNotNull { entry ->
        runCatching {
            val obj = entry.asJsonObject
            val keyword = obj.get("keyword").asString.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val type = SearchType.entries.find { it.name == obj.get("type")?.takeUnless { it.isJsonNull }?.asString }
                ?: SearchType.ILLUST
            val filters = obj.get("filters")?.takeIf { it.isJsonObject }?.asJsonObject ?: JsonObject()
            fun value(key: String) = filters.get(key)?.takeIf { it.isJsonPrimitive }?.asString
            val ai = value("aiType")
            val r18 = value("r18Mode")
            val defaults = SearchFilters()
            SavedSearch(keyword, type, gson.fromJson(filters, SearchFilters::class.java).copy(
                sort = value("sort") ?: defaults.sort,
                searchTarget = value("searchTarget") ?: defaults.searchTarget,
                aiType = AiFilter.entries.find { it.name == ai } ?: AiFilter.fromWire(ai?.toIntOrNull() ?: 0),
                r18Mode = R18Filter.entries.find { it.name == r18 } ?: R18Filter.fromWire(r18?.toIntOrNull() ?: 0),
            ))
        }.getOrNull()
    }
}
