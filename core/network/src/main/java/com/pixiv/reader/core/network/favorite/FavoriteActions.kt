package com.pixiv.reader.core.network.favorite

import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.interaction.BookmarkWrites
import com.pixiv.reader.core.interaction.InteractionVersion
import com.pixiv.reader.core.interaction.RelationChange
import com.pixiv.reader.core.interaction.RelationWrites
import com.pixiv.api.PixivConstants
import com.pixiv.api.network.AppApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import javax.inject.Singleton

/** 收藏和关注维护跨页面的乐观状态，追更状态由各页面自行维护。 */
@Singleton
class FavoriteActions private constructor(
    private val currentApi: () -> AppApi,
    private val version: () -> InteractionVersion,
) {
    internal constructor(api: AppApi) : this({ api }, { InteractionVersion(0, Unit) })
    @Inject constructor(pixivRepository: PixivRepository) : this({ pixivRepository.api }, {
        val client = pixivRepository.pixivApi
        InteractionVersion(client.session.snapshot().generation, client)
    })

    internal val bookmarks = BookmarkWrites(version)
    private val _sessionResets = MutableStateFlow(0L)
    val sessionResets = _sessionResets.asStateFlow()
    private val api get() = currentApi()
    fun interactionVersion() = version()

    /** 全局一键收藏默认可见性（由应用层随 UserPreferences 同步更新）。 */
    @Volatile
    var defaultBookmarkRestrict: String = PixivConstants.RESTRICT_PUBLIC

    private class ToggleLock {
        val mutex = Mutex()
        var users = 0
    }

    private val toggleLocks = mutableMapOf<Pair<StateFlow<Map<Long, Boolean>>, Long>, ToggleLock>()

    private val _illustBookmarks = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val illustBookmarks: StateFlow<Map<Long, Boolean>> = _illustBookmarks.asStateFlow()

    private val _novelBookmarks = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val novelBookmarks: StateFlow<Map<Long, Boolean>> = _novelBookmarks.asStateFlow()

    private val _followedUsers = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val followedUsers: StateFlow<Map<Long, Boolean>> = _followedUsers.asStateFlow()

    fun setIllustBookmarkState(illustId: Long, isBookmarked: Boolean) {
        _illustBookmarks.update { it + (illustId to isBookmarked) }
    }

    fun setNovelBookmarkState(novelId: Long, isBookmarked: Boolean) {
        _novelBookmarks.update { it + (novelId to isBookmarked) }
    }

    fun setUserFollowState(userId: Long, isFollowed: Boolean) {
        _followedUsers.update { it + (userId to isFollowed) }
    }

    fun clearSessionOverrides() = synchronized(toggleLocks) {
        // 旧会话排队中的操作不得在新账号下发出，迟到的失败也不能覆盖新账号状态。
        bookmarks.clear()
        _sessionResets.update { it + 1 }
        toggleLocks.clear()
        _illustBookmarks.value = emptyMap()
        _novelBookmarks.value = emptyMap()
        _followedUsers.value = emptyMap()
    }

    suspend fun toggleIllustFavorite(
        illustId: Long,
        nowFavorite: Boolean,
        restrict: String = defaultBookmarkRestrict,
        tags: List<String> = emptyList(),
        previous: Boolean = !nowFavorite,
    ): Result<Unit> = bookmarks.submit(
        "illust:$illustId", nowFavorite, BookmarkDraft(restrict == PixivConstants.RESTRICT_PRIVATE, tags),
        current = { _illustBookmarks.value[illustId] ?: previous },
        publish = { enabled, _ -> setIllustBookmarkState(illustId, enabled) },
    ) {
        if (nowFavorite) api.bookmarkIllust(illustId, restrict, tags)
        else api.unbookmarkIllust(illustId)
    }

    suspend fun toggleNovelFavorite(
        novelId: Long,
        nowFavorite: Boolean,
        restrict: String = defaultBookmarkRestrict,
        tags: List<String> = emptyList(),
        previous: Boolean = !nowFavorite,
    ): Result<Unit> = bookmarks.submit(
        "novel:$novelId", nowFavorite, BookmarkDraft(restrict == PixivConstants.RESTRICT_PRIVATE, tags),
        current = { _novelBookmarks.value[novelId] ?: previous },
        publish = { enabled, _ -> setNovelBookmarkState(novelId, enabled) },
    ) {
        if (nowFavorite) api.bookmarkNovel(novelId, restrict, tags)
        else api.unbookmarkNovel(novelId)
    }

    suspend fun toggleFollowUser(
        userId: Long,
        nowFollowed: Boolean,
        restrict: String = PixivConstants.RESTRICT_PUBLIC,
    ): Result<Unit> = runOptimisticToggle(_followedUsers, userId, nowFollowed) {
        if (nowFollowed) api.followUser(userId, restrict)
        else api.unfollowUser(userId)
    }

    private suspend fun runOptimisticToggle(
        state: MutableStateFlow<Map<Long, Boolean>>,
        id: Long,
        targetValue: Boolean,
        action: suspend () -> Unit,
    ): Result<Unit> {
        val key = state to id
        val lock = synchronized(toggleLocks) {
            toggleLocks.getOrPut(key) { ToggleLock() }.also { it.users++ }
        }
        try {
            return lock.mutex.withLock {
                // 只在上一笔操作完成后取回滚基线，插画和小说的同号 ID 互不阻塞。
                val previous = synchronized(toggleLocks) {
                    if (toggleLocks[key] !== lock) throw CancellationException("Session changed")
                    state.getAndUpdate { it + (id to targetValue) }[id] ?: !targetValue
                }
                var succeeded = false
                try {
                    runDirect { action() }.also { succeeded = it.isSuccess }
                } finally {
                    if (!succeeded) synchronized(toggleLocks) {
                        if (toggleLocks[key] === lock) {
                            state.update { current ->
                                if (current[id] == targetValue) current + (id to previous) else current
                            }
                        }
                    }
                }
            }
        } finally {
            synchronized(toggleLocks) {
                lock.users--
                if (lock.users == 0 && toggleLocks[key] === lock) toggleLocks.remove(key)
            }
        }
    }

    suspend fun toggleMangaWatchlist(
        seriesId: Long,
        nowWatchlisted: Boolean,
    ): Result<Unit> = runDirect<Unit> {
        if (nowWatchlisted) api.addWatchlistManga(seriesId)
        else api.removeWatchlistManga(seriesId)
    }

    suspend fun toggleNovelWatchlist(
        seriesId: Long,
        nowWatchlisted: Boolean,
    ): Result<Unit> = runDirect<Unit> {
        if (nowWatchlisted) api.addWatchlistNovel(seriesId)
        else api.removeWatchlistNovel(seriesId)
    }

    // fire-and-forget 静默变体：不回传失败，仅用于卡片快捷操作
    fun toggleIllustFavoriteSilent(
        scope: CoroutineScope,
        illustId: Long,
        nowFavorite: Boolean,
        restrict: String = defaultBookmarkRestrict,
        tags: List<String> = emptyList(),
    ) {
        val submitted = version()
        scope.launch { if (submitted == version()) toggleIllustFavorite(illustId, nowFavorite, restrict, tags) }
    }

    fun toggleNovelFavoriteSilent(
        scope: CoroutineScope,
        novelId: Long,
        nowFavorite: Boolean,
        restrict: String = defaultBookmarkRestrict,
        tags: List<String> = emptyList(),
    ) {
        val submitted = version()
        scope.launch { if (submitted == version()) toggleNovelFavorite(novelId, nowFavorite, restrict, tags) }
    }

    fun toggleFollowUserSilent(
        scope: CoroutineScope,
        userId: Long,
        nowFollowed: Boolean,
        restrict: String = PixivConstants.RESTRICT_PUBLIC,
    ) {
        scope.launch { toggleFollowUser(userId, nowFollowed, restrict) }
    }
}

private inline fun <T> runDirect(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: Exception) {
    Result.failure(e)
}
