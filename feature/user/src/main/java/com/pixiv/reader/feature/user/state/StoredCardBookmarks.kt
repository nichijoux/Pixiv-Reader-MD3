package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.interaction.bookmarkUnknownIfAbsent
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

class StoredCardBookmarks @Inject constructor(
    private val repository: PixivRepository,
    private val favorites: FavoriteActions,
) {
    private val pending = mutableSetOf<Pair<String, Long>>()

    suspend fun bookmarkIfAbsent(type: String, id: Long): Result<Unit> {
        val key = type to id
        if (!pending.add(key)) return Result.success(Unit)
        try {
            return runCatching {
                val session = repository.pixivApi.session
                val isIllust = type == "illust"
                check(isIllust || type == "novel")
                bookmarkUnknownIfAbsent(
                    generation = { favorites.interactionVersion().takeIf { session.snapshot().account != null } },
                    isKnown = {
                        val current = if (isIllust) favorites.illustBookmarks.value else favorites.novelBookmarks.value
                        id in current
                    },
                    lookup = {
                        val response = if (isIllust) repository.api.getIllustBookmarkDetail(id)
                        else repository.api.getNovelBookmarkDetail(id)
                        checkNotNull(response.bookmark_detail).is_bookmarked
                    },
                    markKnownBookmarked = {
                        if (isIllust) favorites.setIllustBookmarkState(id, true)
                        else favorites.setNovelBookmarkState(id, true)
                    },
                    addBookmark = {
                        if (isIllust) favorites.toggleIllustFavorite(id, true).getOrThrow()
                        else favorites.toggleNovelFavorite(id, true).getOrThrow()
                    },
                )
            }.onFailure { if (it is CancellationException) throw it }
        } finally {
            pending.remove(key)
        }
    }
}
