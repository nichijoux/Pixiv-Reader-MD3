package com.pixiv.reader.feature.novel.data

import com.pixiv.reader.core.novel.export.isCompleteChapter
import java.io.File
import java.io.IOException
import com.pixiv.api.model.ImageUrls
import com.pixiv.api.model.Novel
import com.pixiv.api.model.Series
import com.pixiv.api.model.User
import com.pixiv.reader.core.novel.codec.NovelDocumentCodec
import com.pixiv.reader.core.novel.model.NovelDocument
import org.json.JSONObject

internal fun encodeChapterCache(novel: Novel, document: NovelDocument): String {
    val obj = JSONObject()
    obj.put("id", novel.id)
    obj.put("title", novel.title.orEmpty())
    obj.put("caption", novel.caption.orEmpty())
    novel.create_date?.let { obj.put("createDate", it) }
    novel.text_length?.let { obj.put("textLength", it) }
    novel.total_bookmarks?.let { obj.put("totalBookmarks", it) }
    novel.series?.let {
        obj.put("seriesId", it.id)
        obj.put("seriesTitle", it.title.orEmpty())
    }
    novel.user?.let {
        obj.put("userName", it.name.orEmpty())
        // 作者 ID 与头像一并缓存，断点续传后文件名模板与下载索引快照仍可取回完整作者信息。
        obj.put("userId", it.id)
        it.profile_image_urls?.best()?.let { avatar -> obj.put("userAvatar", avatar) }
    }
    novel.image_urls?.medium?.let { obj.put("cover", it) }
    obj.put("document", NovelDocumentCodec.encode(document))
    return obj.toString()
}

internal fun decodeChapterCache(json: String): Pair<Novel, NovelDocument>? = runCatching {
    val obj = JSONObject(json)
    val id = obj.optLong("id")
    val doc = NovelDocumentCodec.decode(obj.optString("document")) ?: return@runCatching null
    val userAvatar = obj.optString("userAvatar").ifEmpty { null }
    val novel = Novel(
        id = id,
        title = obj.optString("title"),
        caption = obj.optString("caption").ifEmpty { null },
        image_urls = ImageUrls(medium = obj.optString("cover").ifEmpty { null }),
        create_date = obj.optString("createDate").ifEmpty { null },
        text_length = if (obj.has("textLength")) obj.optInt("textLength") else null,
        total_bookmarks = if (obj.has("totalBookmarks")) obj.optInt("totalBookmarks") else null,
        series = if (obj.has("seriesId")) Series(
            obj.optLong("seriesId"),
            obj.optString("seriesTitle")
        ) else null,
        user = obj.optString("userName").takeIf { it.isNotEmpty() }
            ?.let {
                User(
                    id = obj.optLong("userId", 0L),
                    name = it,
                    profile_image_urls = userAvatar?.let { url -> ImageUrls(medium = url) },
                )
            },
    )
    novel to doc
}.getOrNull()

internal suspend fun loadExportChapter(
    cache: File,
    chapterId: Long,
    index: Int,
    fetch: suspend () -> Pair<Novel, NovelDocument>,
): Pair<Novel, NovelDocument> {
    val file = File(cache, "chapter_${index}_$chapterId.json")
    val restored = if (file.isFile) try {
        decodeChapterCache(file.readText())
    } catch (_: IOException) {
        null
    } else null
    if (restored?.first?.id == chapterId && restored.second.isCompleteChapter()) return restored
    val loaded = fetch()
    require(loaded.first.id == chapterId && loaded.second.isCompleteChapter())
    runCatching { file.writeText(encodeChapterCache(loaded.first, loaded.second)) }
    return loaded
}
