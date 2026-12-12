package com.pixiv.reader.core.network.favorite

import com.pixiv.api.PixivConstants
import com.pixiv.api.network.AppApi
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import javax.inject.Singleton

/** 收藏 / 关注 / 追更统一动作，维护进程级乐观覆盖状态供跨页面同步；失败或取消时自动回滚。 */
@Singleton
class FavoriteActions private constructor(
    private val currentApi: () -> AppApi,
) {
    internal constructor(api: AppApi) : this({ api })
    @Inject constructor(pixivRepository: PixivRepository) : this({ pixivRepository.api })
    private val api get() = currentApi()

    /** 全局一键收藏默认可见性（由应用层随 UserPreferences 同步更新）。 */
    @Volatile
    var defaultBookmarkRestrict: String = PixivConstants.RESTRICT_PUBLIC

    private val followLocks = ConcurrentHashMap<Long, Mutex>()

    private val _illustBookmarks = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val illustBookmarks: StateFlow<Map<Long, Boolean>> = _illustBookmarks.asStateFlow()

    private val _novelBookmarks = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val novelBookmarks: StateFlow<Map<Long, Boolean>> = _novelBookmarks.asStateFlow()

    private val _followedUsers = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val followedUsers: StateFlow<Map<Long, Boolean>> = _followedUsers.asStateFlow()

    private val _mangaWatchlist = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val mangaWatchlist: StateFlow<Map<Long, Boolean>> = _mangaWatchlist.asStateFlow()

    private val _novelWatchlist = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val novelWatchlist: StateFlow<Map<Long, Boolean>> = _novelWatchlist.asStateFlow()

    fun setIllustBookmarkState(illustId: Long, isBookmarked: Boolean) {
        _illustBookmarks.update { it + (illustId to isBookmarked) }
    }

    fun setNovelBookmarkState(novelId: Long, isBookmarked: Boolean) {
        _novelBookmarks.update { it + (novelId to isBookmarked) }
    }

    fun setUserFollowState(userId: Long, isFollowed: Boolean) {
        _followedUsers.update { it + (userId to isFollowed) }
    }

    fun clearSessionOverrides() {
        _illustBookmarks.value = emptyMap()
        _novelBookmarks.value = emptyMap()
        _followedUsers.value = emptyMap()
        _mangaWatchlist.value = emptyMap()
        _novelWatchlist.value = emptyMap()
    }

    suspend fun toggleIllustFavorite(
        illustId: Long,
        nowFavorite: Boolean,
        restrict: String = defaultBookmarkRestrict,
        tags: List<String> = emptyList(),
    ): Result<Unit> = runOptimisticToggle(_illustBookmarks, illustId, nowFavorite) {
        if (nowFavorite) api.bookmarkIllust(illustId, restrict, tags)
        else api.unbookmarkIllust(illustId)
    }

    suspend fun toggleNovelFavorite(
        novelId: Long,
        nowFavorite: Boolean,
        restrict: String = defaultBookmarkRestrict,
        tags: List<String> = emptyList(),
    ): Result<Unit> = runOptimisticToggle(_novelBookmarks, novelId, nowFavorite) {
        if (nowFavorite) api.bookmarkNovel(novelId, restrict, tags)
        else api.unbookmarkNovel(novelId)
    }

    suspend fun toggleFollowUser(
        userId: Long,
        nowFollowed: Boolean,
        restrict: String = PixivConstants.RESTRICT_PUBLIC,
    ): Result<Unit> = followLocks.computeIfAbsent(userId) { Mutex() }.withLock {
        // 读旧值也必须在锁内，失败才能回滚到上一笔已完成操作的状态。
        runOptimisticToggle(_followedUsers, userId, nowFollowed) {
            if (nowFollowed) api.followUser(userId, restrict)
            else api.unfollowUser(userId)
        }
    }

    private inline fun runOptimisticToggle(
        state: MutableStateFlow<Map<Long, Boolean>>,
        id: Long,
        targetValue: Boolean,
        action: () -> Unit,
    ): Result<Unit> {
        var previous: Boolean? = null
        state.update { current ->
            previous = current[id]
            current + (id to targetValue)
        }
        val rollbackValue = previous ?: !targetValue
        val result = try {
            runDirect(action)
        } catch (e: CancellationException) {
            state.update { current ->
                if (current[id] == targetValue) current + (id to rollbackValue) else current
            }
            throw e
        }
        if (result.isFailure) {
            state.update { current ->
                if (current[id] == targetValue) current + (id to rollbackValue) else current
            }
        }
        return result
    }

    suspend fun toggleMangaWatchlist(
        seriesId: Long,
        nowWatchlisted: Boolean,
    ): Result<Unit> = runOptimisticToggle(_mangaWatchlist, seriesId, nowWatchlisted) {
        if (nowWatchlisted) api.addWatchlistManga(seriesId)
        else api.removeWatchlistManga(seriesId)
    }

    suspend fun toggleNovelWatchlist(
        seriesId: Long,
        nowWatchlisted: Boolean,
    ): Result<Unit> = runOptimisticToggle(_novelWatchlist, seriesId, nowWatchlisted) {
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
        scope.launch { toggleIllustFavorite(illustId, nowFavorite, restrict, tags) }
    }

    fun toggleNovelFavoriteSilent(
        scope: CoroutineScope,
        novelId: Long,
        nowFavorite: Boolean,
        restrict: String = defaultBookmarkRestrict,
        tags: List<String> = emptyList(),
    ) {
        scope.launch { toggleNovelFavorite(novelId, nowFavorite, restrict, tags) }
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
