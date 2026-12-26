package com.pixiv.reader.core.network.favorite

import com.pixiv.api.model.BookmarkTag
import com.pixiv.reader.shared.BookmarkDetails
import com.pixiv.reader.shared.RelationSource
import com.pixiv.reader.shared.Work
import com.pixiv.api.PixivConstants
import com.pixiv.api.model.BookmarkDetail
import com.pixiv.reader.core.network.AppRequests
import com.pixiv.reader.core.interaction.BookmarkDraft

open class PixivRelations(private val requests: () -> AppRequests) : RelationSource {
    override suspend fun bookmarkDetails(work: Work): BookmarkDetails {
        val detail = requireNotNull(requests().readBookmark(work.id, work.isNovel))
        val draft = detail.draft()
        return BookmarkDetails(draft.privateOnly, draft.tags, detail.is_bookmarked)
    }

    override suspend fun bookmark(work: Work, value: Boolean, privateOnly: Boolean, tags: List<String>) {
        require(work.isImage || work.isNovel)
        requests().changeBookmark(work.id, work.isNovel, value, BookmarkDraft(privateOnly, tags))
    }

    override suspend fun follow(id: Long, value: Boolean, privateOnly: Boolean) =
        requests().changeFollow(id, value, privateOnly)

    override suspend fun watch(seriesId: Long, novel: Boolean, add: Boolean) =
        requests().changeWatch(seriesId, novel, add)
}

val Boolean.restrict: String
    get() = if (this) PixivConstants.RESTRICT_PRIVATE else PixivConstants.RESTRICT_PUBLIC

suspend fun AppRequests.readBookmark(id: Long, novel: Boolean): BookmarkDetail? = invoke {
    (if (novel) getNovelBookmarkDetail(id) else getIllustBookmarkDetail(id)).bookmark_detail
}

private fun List<BookmarkTag?>?.tagNames() = orEmpty().mapNotNull { it?.name }

fun BookmarkDetail.draft() = BookmarkDraft(
    restrict == PixivConstants.RESTRICT_PRIVATE,
    tags.tagNames(),
)

suspend fun AppRequests.bookmarkTagNames(owner: Long, novel: Boolean, privateOnly: Boolean): List<String> = invoke {
    val response = if (novel) getNovelBookmarkTags(owner, privateOnly.restrict)
        else getIllustBookmarkTags(owner, privateOnly.restrict)
    response.tags.tagNames()
}

suspend fun AppRequests.changeBookmark(id: Long, novel: Boolean, enabled: Boolean, draft: BookmarkDraft): Unit = invoke {
    when {
        novel && enabled -> bookmarkNovel(id, draft.privateOnly.restrict, draft.tags)
        novel -> unbookmarkNovel(id)
        enabled -> bookmarkIllust(id, draft.privateOnly.restrict, draft.tags)
        else -> unbookmarkIllust(id)
    }
}

suspend fun AppRequests.changeFollow(id: Long, enabled: Boolean, privateOnly: Boolean): Unit = invoke {
    if (enabled) followUser(id, privateOnly.restrict) else unfollowUser(id)
}

suspend fun AppRequests.changeWatch(id: Long, novel: Boolean, enabled: Boolean): Unit = invoke {
    when {
        novel && enabled -> addWatchlistNovel(id)
        novel -> removeWatchlistNovel(id)
        enabled -> addWatchlistManga(id)
        else -> removeWatchlistManga(id)
    }
}
