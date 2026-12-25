package com.pixiv.reader.core.network.favorite

import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope

class BookmarkEditorFactory @Inject constructor(
    private val client: PixivRepository,
    private val favorites: FavoriteActions,
) {
    fun create(scope: CoroutineScope, type: String, targetId: () -> Long) = BookmarkEditor(
        scope = scope,
        currentApi = { client.api },
        favorites = favorites,
        targetType = type,
        targetId = targetId,
        uid = { client.pixivApi.session.loggedInUid },
    ).also { it.observeConfirmedEdits() }
}
