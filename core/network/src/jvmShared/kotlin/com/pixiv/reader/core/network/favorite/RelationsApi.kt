package com.pixiv.reader.core.network.favorite

import com.pixiv.api.PixivConstants
import com.pixiv.api.model.BookmarkDetail
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.interaction.BookmarkDraft

val Boolean.restrict: String
    get() = if (this) PixivConstants.RESTRICT_PRIVATE else PixivConstants.RESTRICT_PUBLIC

suspend fun AppApi.readBookmark(id: Long, novel: Boolean): BookmarkDetail? =
    (if (novel) getNovelBookmarkDetail(id) else getIllustBookmarkDetail(id)).bookmark_detail

fun BookmarkDetail.draft() = BookmarkDraft(
    restrict == PixivConstants.RESTRICT_PRIVATE,
    tags.orEmpty().mapNotNull { it?.name },
)

suspend fun AppApi.bookmarkTagNames(owner: Long, novel: Boolean, privateOnly: Boolean): List<String> {
    val response = if (novel) getNovelBookmarkTags(owner, privateOnly.restrict)
        else getIllustBookmarkTags(owner, privateOnly.restrict)
    return response.tags.orEmpty().mapNotNull { it?.name }
}

suspend fun AppApi.changeBookmark(id: Long, novel: Boolean, enabled: Boolean, draft: BookmarkDraft) {
    when {
        novel && enabled -> bookmarkNovel(id, draft.privateOnly.restrict, draft.tags)
        novel -> unbookmarkNovel(id)
        enabled -> bookmarkIllust(id, draft.privateOnly.restrict, draft.tags)
        else -> unbookmarkIllust(id)
    }
}

suspend fun AppApi.changeFollow(id: Long, enabled: Boolean, privateOnly: Boolean) {
    if (enabled) followUser(id, privateOnly.restrict) else unfollowUser(id)
}

suspend fun AppApi.changeWatch(id: Long, novel: Boolean, enabled: Boolean) {
    when {
        novel && enabled -> addWatchlistNovel(id)
        novel -> removeWatchlistNovel(id)
        enabled -> addWatchlistManga(id)
        else -> removeWatchlistManga(id)
    }
}
