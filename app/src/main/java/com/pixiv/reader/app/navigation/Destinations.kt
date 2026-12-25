package com.pixiv.reader.app.navigation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@SerialName("illust")
internal data class IllustDestination(val illustId: Long)

@Serializable
@SerialName("novel")
internal data class NovelDestination(val novelId: Long)

@Serializable
@SerialName("user")
internal data class UserDestination(val userId: Long)

@Serializable
@SerialName("novel_series")
internal data class NovelSeriesDestination(val seriesId: Long)

@Serializable
@SerialName("illust_series")
internal data class MangaSeriesDestination(val seriesId: Long)

@Serializable
@SerialName("reader")
internal data class ReaderDestination(val novelId: Long, val toEnd: Boolean = false)

@Serializable
@SerialName("local_reader")
internal data class LocalReaderDestination(
    val novelId: Long,
    val format: String,
    val scope: String = "",
    val resumeKey: String? = null,
) {
    companion object {
        // 老分册的 sourceKey 为 format:partial:正文摘要，摘要不属于下载条目的主键。
        fun resume(id: Long, sourceKey: String): LocalReaderDestination {
            val format = sourceKey.substringBefore(':')
            val scope = sourceKey.substringAfter(':', "").substringBefore(':')
            return LocalReaderDestination(id, format, scope, resumeKey = sourceKey)
        }
    }
}

@Serializable
@SerialName("local_document")
internal data class LocalDocumentDestination(val documentUri: String)

@Serializable
@SerialName("viewer")
internal data class ViewerDestination(val illustId: Long, val page: Int = 0)

@Serializable
@SerialName("local_illust")
internal data class LocalIllustDestination(val illustId: Long)

@Serializable
@SerialName("local_illust_page")
internal data class LocalIllustPageDestination(val illustId: Long, val scopeKey: String)

@Serializable
@SerialName("illust_bookmark_users")
internal data class BookmarkUsersDestination(val illustId: Long)

@Serializable
@SerialName("user_bookmarks")
internal data class UserBookmarksDestination(val userId: Long)

@Serializable
@SerialName("user_following")
internal data class UserFollowingDestination(val userId: Long)
