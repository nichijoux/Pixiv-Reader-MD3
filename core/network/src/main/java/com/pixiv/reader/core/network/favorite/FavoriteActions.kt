package com.pixiv.reader.core.network.favorite

import com.pixiv.reader.core.interaction.RemoteBlocks
import com.pixiv.reader.core.interaction.ToggleWrites
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.interaction.BookmarkWrites
import com.pixiv.reader.core.interaction.InteractionVersion
import com.pixiv.api.PixivConstants
import com.pixiv.api.model.BookmarkDetail
import com.pixiv.api.network.AppApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import javax.inject.Singleton

/** 切换账号时由 SessionRepository 一并清空收藏、关注与两类追更状态。 */
@Singleton
class FavoriteActions private constructor(
    private val currentApi: () -> AppApi,
    private val version: () -> InteractionVersion,
) {
    internal constructor(api: AppApi) : this({ api }, { InteractionVersion(0, Unit) })
    @Inject constructor(pixivRepository: PixivRepository) :
        this({ pixivRepository.api }, pixivRepository::interactionVersion)

    internal val bookmarks = BookmarkWrites(version)
    private val _sessionResets = MutableStateFlow(0L)
    val sessionResets = _sessionResets.asStateFlow()
    private val api get() = currentApi()
    fun interactionVersion() = version()

    fun connectionCheck(): () -> Boolean {
        val expected = version()
        return { version() == expected }
    }

    /** 全局一键收藏默认可见性（由应用层随 UserPreferences 同步更新）。 */
    @Volatile
    var defaultBookmarkRestrict: String = PixivConstants.RESTRICT_PUBLIC

    private val _illustBookmarks = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val illustBookmarks: StateFlow<Map<Long, Boolean>> = _illustBookmarks.asStateFlow()

    private val _novelBookmarks = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val novelBookmarks: StateFlow<Map<Long, Boolean>> = _novelBookmarks.asStateFlow()

    private val _followedUsers = MutableStateFlow<Map<Long, Boolean>>(emptyMap())
    val followedUsers: StateFlow<Map<Long, Boolean>> = _followedUsers.asStateFlow()

    val remoteBlocks = RemoteBlocks(version)
    private val follows = ToggleWrites<Long>(version) { id, state ->
        _followedUsers.update { it + (id to state.isOn) }
    }
    private val manga = ToggleWrites<Long>(version)
    private val novels = ToggleWrites<Long>(version)
    val followStates = follows.states
    val mangaWatchlist = manga.states
    val novelWatchlist = novels.states

    fun watchUndo(seriesId: Long, novel: Boolean) = (if (novel) novels else manga).undoRemoval(seriesId)

    fun resetWatchUndo(novel: Boolean) = (if (novel) novels else manga).undo.clear()

    suspend fun bookmarkDetail(id: Long, illust: Boolean): BookmarkDetail? {
        val response = if (illust) api.getIllustBookmarkDetail(id) else api.getNovelBookmarkDetail(id)
        return response.bookmark_detail
    }

    fun setIllustBookmarkState(illustId: Long, isBookmarked: Boolean) {
        _illustBookmarks.update { it + (illustId to isBookmarked) }
    }

    fun setNovelBookmarkState(novelId: Long, isBookmarked: Boolean) {
        _novelBookmarks.update { it + (novelId to isBookmarked) }
    }

    fun setUserFollowState(userId: Long, isFollowed: Boolean) = follows.initial(userId, isFollowed)

    fun clearSessionOverrides() {
        bookmarks.clear()
        remoteBlocks.clear()
        follows.clear()
        manga.clear()
        novels.clear()
        _sessionResets.update { it + 1 }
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
    ): Result<Unit> = follows.change(userId, nowFollowed, restrict == PixivConstants.RESTRICT_PRIVATE) {
        if (nowFollowed) api.followUser(userId, restrict)
        else api.unfollowUser(userId)
    }

    suspend fun toggleMangaWatchlist(
        seriesId: Long,
        nowWatchlisted: Boolean,
    ): Result<Unit> = manga.change(seriesId, nowWatchlisted) {
        if (nowWatchlisted) api.addWatchlistManga(seriesId)
        else api.removeWatchlistManga(seriesId)
    }

    suspend fun toggleNovelWatchlist(
        seriesId: Long,
        nowWatchlisted: Boolean,
    ): Result<Unit> = novels.change(seriesId, nowWatchlisted) {
        if (nowWatchlisted) api.addWatchlistNovel(seriesId)
        else api.removeWatchlistNovel(seriesId)
    }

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
        val submitted = version()
        scope.launch {
            if (submitted == version() && followStates.value[userId]?.inFlight != true) {
                toggleFollowUser(userId, nowFollowed, restrict)
            }
        }
    }
}
