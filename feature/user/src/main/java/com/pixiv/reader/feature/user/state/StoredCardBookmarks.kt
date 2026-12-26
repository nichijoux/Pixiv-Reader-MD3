package com.pixiv.reader.feature.user.state

import com.pixiv.reader.shared.bookmarkWork
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject

class StoredCardBookmarks @Inject constructor(
    private val repository: PixivRepository,
    private val favorites: FavoriteActions,
) {
    suspend fun bookmarkIfAbsent(type: String, id: Long): Result<Unit> {
        if (type != "illust" && type != "novel") return Result.failure(IllegalArgumentException(type))
        val session = repository.pixivApi.session
        return favorites.bookmarkStored(bookmarkWork(id, type == "novel"), favorites.defaultPrivate) { session.snapshot().account != null }
    }
}
