package com.pixiv.reader.core.network.favorite

import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope

class BookmarkEditorFactory @Inject constructor(private val client: PixivRepository) {
    fun create(scope: CoroutineScope, type: String, targetId: () -> Long) = BookmarkEditor(
        scope = scope,
        currentApi = { client.api },
        targetType = type,
        targetId = targetId,
        uid = { client.pixivApi.session.loggedInUid },
    )
}
