package com.pixiv.reader.core.network.favorite

import com.pixiv.api.PixivConstants
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope

class BookmarkEditorFactory @Inject constructor(
    private val client: PixivRepository,
    private val favorites: FavoriteActions,
) {
    fun create(scope: CoroutineScope, type: String, targetId: () -> Long) =
        editor(scope, type, targetId).also { it.observeConfirmedEdits() }

    // 快捷编辑器与应用同寿命，不为每次长按新增长期订阅。
    fun quick(scope: CoroutineScope, type: String, id: Long, initial: Boolean): BookmarkEditor {
        val states = if (type == "illust") favorites.illustBookmarks else favorites.novelBookmarks
        return editor(scope, type, { id }) { favorites.defaultBookmarkRestrict }.apply {
            onTargetLoaded(states.value[id] ?: initial)
            open()
        }
    }

    private fun editor(
        scope: CoroutineScope, type: String, targetId: () -> Long,
        restrict: () -> String = { PixivConstants.RESTRICT_PUBLIC },
    ) = BookmarkEditor(
        scope = scope,
        currentApi = { client.api },
        favorites = favorites,
        targetType = type,
        targetId = targetId,
        uid = { client.pixivApi.session.loggedInUid },
        defaultRestrict = restrict,
    )
}
