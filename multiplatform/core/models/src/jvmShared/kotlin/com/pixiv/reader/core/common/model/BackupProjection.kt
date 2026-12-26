package com.pixiv.reader.core.common.model

import com.google.gson.Gson
import com.google.gson.JsonArray
import com.google.gson.JsonElement
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.pixiv.reader.core.datastore.PreferencesBackupSnapshot
import com.pixiv.reader.feature.discover.state.SAVED_SEARCH_LIMIT
import com.pixiv.reader.feature.discover.state.SavedSearch
import com.pixiv.reader.feature.discover.state.decodeSearchHistory
import java.net.URI

private val backupGson = Gson()

fun portableImage(value: String?): String? {
    if (value.isNullOrBlank()) return null
    val uri = runCatching { URI(value) }.getOrNull() ?: return null
    val host = uri.host?.lowercase() ?: return null
    return value.takeIf {
        uri.scheme == "https" && (uri.port == -1 || uri.port == 443) && uri.rawUserInfo == null &&
            (host.endsWith(".pximg.net") || host.endsWith(".pixiv.net"))
    }
}

fun portablePages(urls: List<String?>?): List<String> {
    val pages = urls.orEmpty().map { portableImage(it).orEmpty() }
    return if (pages.all(String::isEmpty)) emptyList() else pages
}

fun BackupCard.portableCard() = copy(
    width = width.coerceAtLeast(0), height = height.coerceAtLeast(0), pageCount = pageCount.coerceAtLeast(1),
    coverUrl = portableImage(coverUrl), authorAvatarUrl = portableImage(authorAvatarUrl),
    originalUrls = portablePages(originalUrls), tags = tags.orEmpty().filterNotNull(),
)

fun mergeSavedSearches(current: List<SavedSearch>, fromBackup: String?): List<SavedSearch> =
    (current + decodeSearchHistory(fromBackup, backupGson)).distinct().take(SAVED_SEARCH_LIMIT)

fun mergeSavedSearches(current: String?, fromBackup: String): String? {
    val before = decodeSearchHistory(current, backupGson)
    val after = mergeSavedSearches(before, fromBackup)
    return if (before == after) current else backupGson.toJson(after)
}

fun PreferencesBackupSnapshot.portablePreferences() = copy(
    saucenaoApiKey = null,
    savedSearchesJson = savedSearchesJson?.let { mergeSavedSearches(null, it) },
)

// v1 的 payloadJson 是嵌套的旧版扁平卡片或完整插画。保留两种结构和页槽，排除登录态、本地路径等字段。
private val cardFields = setOf(
    "id", "title", "kind", "width", "height", "pageCount", "authorId", "authorName", "publishDate",
    "seriesTitle", "seriesId", "favoriteCount", "bookmarks", "wordCount", "serverMuted", "isR18", "isAi",
    "type", "caption", "create_date", "page_count", "sanity_level", "x_restrict", "restrict", "total_view",
    "total_bookmarks", "visible", "is_muted", "illust_ai_type",
)
private val imageFields = setOf("url", "large", "medium", "original", "small", "square_medium", "px_16x16", "px_50x50", "px_170x170")
private val userFields = setOf("id", "name", "account", "gender")
private val tagFields = setOf("name", "translated_name")
private val seriesFields = setOf("id", "title")

private fun JsonObject.only(fields: Set<String>) = JsonObject().also { out ->
    for ((key, value) in entrySet()) if (key in fields && value.isJsonPrimitive) out.add(key, value)
}

private fun JsonElement?.stringValue() = this?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString

private fun JsonObject.copyImagesTo(out: JsonObject, key: String) {
    val source = get(key)?.takeIf { it.isJsonObject }?.asJsonObject ?: return
    val images = JsonObject()
    for ((field, value) in source.entrySet()) {
        if (field in imageFields) portableImage(value.stringValue())?.let { images.addProperty(field, it) }
    }
    out.add(key, images)
}

private fun portablePayload(payload: String?): String? {
    if (payload.isNullOrBlank()) return null
    val source = runCatching { JsonParser.parseString(payload).asJsonObject }.getOrNull() ?: return null
    val out = JsonObject()
    for ((key, value) in source.entrySet()) {
        when (key) {
            in cardFields -> if (value.isJsonPrimitive) out.add(key, value)
            "coverUrl", "authorAvatarUrl" -> portableImage(value.stringValue())?.let { out.addProperty(key, it) }
            "image_urls" -> source.copyImagesTo(out, key)
            "user" -> if (value.isJsonObject) {
                val user = value.asJsonObject.only(userFields)
                value.asJsonObject.copyImagesTo(user, "profile_image_urls")
                out.add(key, user)
            }
            "series" -> if (value.isJsonObject) out.add(key, value.asJsonObject.only(seriesFields))
            "tags", "tools" -> if (value.isJsonArray) {
                val tags = JsonArray()
                for (tag in value.asJsonArray) {
                    if (key == "tags" && tag.isJsonObject) tags.add(tag.asJsonObject.only(tagFields))
                    else tag.stringValue()?.let { tags.add(it) }
                }
                out.add(key, tags)
            }
            "originalUrls" -> if (value.isJsonArray) {
                val pages = portablePages(value.asJsonArray.map { it.stringValue() })
                out.add(key, backupGson.toJsonTree(pages))
            }
            "meta_single_page" -> if (value.isJsonObject) {
                val page = JsonObject()
                portableImage(value.asJsonObject["original_image_url"].stringValue())?.let { page.addProperty("original_image_url", it) }
                out.add(key, page)
            }
            "meta_pages" -> if (value.isJsonArray) {
                val pages = JsonArray()
                for (element in value.asJsonArray) {
                    val page = JsonObject()
                    if (element.isJsonObject) element.asJsonObject.copyImagesTo(page, "image_urls")
                    pages.add(page)
                }
                out.add(key, pages)
            }
        }
    }
    return backupGson.toJson(out)
}

private fun LocalBackupDocument.checkedV1(): LocalBackupDocument {
    require(schemaVersion == LocalBackupDocument.CURRENT_SCHEMA_VERSION) { "unsupported_schema_$schemaVersion" }
    return copy(
        browseHistory = browseHistory?.filterNotNull(),
        readLater = readLater?.filterNotNull(),
        searchHistory = searchHistory?.filterNotNull(),
        readingProgress = readingProgress?.filterNotNull(),
    )
}

private fun LocalBackupDocument.projectPayloads() = copy(
    browseHistory = browseHistory?.map { it.copy(coverUrl = portableImage(it.coverUrl), payloadJson = portablePayload(it.payloadJson)) },
    readLater = readLater?.map { it.copy(coverUrl = portableImage(it.coverUrl), payloadJson = portablePayload(it.payloadJson)) },
    readingProgress = readingProgress?.map { it.copy(coverUrl = portableImage(it.coverUrl)) },
)

fun Gson.encodeBackup(document: LocalBackupDocument): String =
    toJson(document.checkedV1().projectPayloads().copy(preferences = document.preferences?.portablePreferences()))

fun Gson.decodeBackup(json: String, requireVersion: Boolean): LocalBackupDocument {
    val document = if (requireVersion) {
        val tree = JsonParser.parseString(json).asJsonObject
        require(tree.get("schemaVersion")?.asInt == LocalBackupDocument.CURRENT_SCHEMA_VERSION)
        fromJson(tree, LocalBackupDocument::class.java)
    } else fromJson(json, LocalBackupDocument::class.java)
    return requireNotNull(document) { "empty_backup" }.checkedV1().projectPayloads()
}

// 扁平卡片在双端沿用相同兜底。旧版稍后再看的完整插画保留原始页槽，交由平台转换。
fun StoredPayload.card(
    gson: Gson,
    fullIllust: ((JsonObject) -> BackupCard)? = null,
): BackupCard? {
    val raw = json ?: return null
    val card = runCatching {
        val tree = JsonParser.parseString(raw).asJsonObject
        if (fullIllust != null && !tree.has("kind") &&
            (tree.has("page_count") || tree.has("image_urls") || tree.has("illust_ai_type"))
        ) fullIllust(tree) else gson.fromJson(tree, BackupCard::class.java)
    }.getOrNull()?.portableCard() ?: return null
    return card.copy(id = id, title = card.title ?: title, coverUrl = card.coverUrl ?: cover)
}
