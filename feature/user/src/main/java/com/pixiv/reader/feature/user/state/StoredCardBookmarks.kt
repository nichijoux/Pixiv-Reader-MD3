package com.pixiv.reader.feature.user.state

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
                    generation = { session.snapshot().let { if (it.account != null) it.generation else null } },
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

// 重复 add 会改写现有公开性和标签，必须先确认当前会话尚未收藏。
internal suspend fun bookmarkUnknownIfAbsent(
    generation: () -> Long?,
    isKnown: () -> Boolean,
    lookup: suspend () -> Boolean,
    markKnownBookmarked: () -> Unit,
    addBookmark: suspend () -> Unit,
) {
    val expected = generation() ?: return
    if (isKnown()) return
    val bookmarked = lookup()
    if (generation() != expected || isKnown()) return
    if (bookmarked) markKnownBookmarked() else addBookmark()
}
