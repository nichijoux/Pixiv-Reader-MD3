package com.pixiv.reader.core.network.favorite

import com.pixiv.reader.core.interaction.BookmarkForm
import com.pixiv.reader.core.interaction.BookmarkSession
import com.pixiv.reader.core.common.model.selectState
import com.pixiv.api.PixivConstants
import kotlinx.coroutines.CoroutineScope

class BookmarkEditor private constructor(
    private val session: BookmarkSession,
) : BookmarkForm by session {
    constructor(
        scope: CoroutineScope,
        favorites: FavoriteActions,
        targetType: String,
        targetId: () -> Long,
        uid: () -> Long,
        defaultRestrict: () -> String = { PixivConstants.RESTRICT_PUBLIC },
    ) : this(BookmarkSession(
        scope, favorites::interactionVersion, favorites.bookmarks, { "$targetType:${targetId()}" },
        defaultPrivate = { defaultRestrict() == PixivConstants.RESTRICT_PRIVATE },
        details = { requireNotNull(favorites.api.readBookmark(targetId(), targetType == "novel")).draft() },
        tags = { privateOnly ->
            val owner = uid()
            if (owner <= 0L) emptyList() else favorites.api.bookmarkTagNames(owner, targetType == "novel", privateOnly)
        },
        submit = { draft, previous ->
            favorites.setBookmark(targetType == "novel", targetId(), true, draft, previous).getOrThrow()
        },
    ))

    val committedRestrict = session.committedPrivate.selectState { it.restrict }
    internal fun observeConfirmedEdits() = session.observeConfirmedEdits()
    fun onTargetLoaded(isBookmarked: Boolean) = session.bind(isBookmarked)
    fun open() = session.open()
    suspend fun save() = session.save()
}
