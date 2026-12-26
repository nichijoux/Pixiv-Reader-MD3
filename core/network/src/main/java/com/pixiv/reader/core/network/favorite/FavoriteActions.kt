package com.pixiv.reader.core.network.favorite

import com.pixiv.reader.core.interaction.WorkBatch
import com.pixiv.reader.core.interaction.BatchOperation
import com.pixiv.reader.core.interaction.BatchResult
import com.pixiv.reader.core.interaction.RemoteBlocks
import com.pixiv.reader.core.interaction.WorkRelations
import com.pixiv.reader.core.interaction.BookmarkDraft
import com.pixiv.reader.core.interaction.InteractionVersion
import com.pixiv.api.PixivConstants
import com.pixiv.api.model.BookmarkDetail
import com.pixiv.api.network.AppApi
import com.pixiv.reader.core.network.AppRequests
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
    private val currentApi: () -> AppRequests,
    private val version: () -> InteractionVersion,
) {
    internal constructor(api: AppApi) : this({ AppRequests(api) }, { InteractionVersion(0, Unit) })
    @Inject constructor(pixivRepository: PixivRepository) :
        this({ pixivRepository.request }, pixivRepository::interactionVersion)

    private val _sessionResets = MutableStateFlow(0L)
    val sessionResets = _sessionResets.asStateFlow()
    internal val api get() = currentApi()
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
    private val relations = WorkRelations(
        version,
        bookmark = { novel, id -> if (novel) novelBookmarks.value[id] else illustBookmarks.value[id] },
        publish = { novel, id, enabled, _ ->
            if (novel) setNovelBookmarkState(id, enabled) else setIllustBookmarkState(id, enabled)
        },
        followChanged = { id, state -> _followedUsers.update { it + (id to state.isOn) } },
    )
    internal val bookmarks = relations.bookmarks
    val followStates = relations.follows.states
    val mangaWatchlist = relations.watchlist(false).states
    val novelWatchlist = relations.watchlist(true).states

    fun watchUndo(seriesId: Long, novel: Boolean) = relations.watchlist(novel).undoRemoval(seriesId)
    fun resetWatchUndo(novel: Boolean) = relations.watchlist(novel).undo.clear()

    suspend fun bookmarkDetail(id: Long, illust: Boolean): BookmarkDetail? = api.readBookmark(id, !illust)

    suspend fun bookmarkStored(id: Long, novel: Boolean, signedIn: () -> Boolean) = relations.bookmarkStored(
        id, novel, signedIn, lookup = { requireNotNull(api.readBookmark(id, novel)).is_bookmarked },
    ) {
        setBookmark(novel, id, true, BookmarkDraft(defaultBookmarkRestrict == PixivConstants.RESTRICT_PRIVATE)).getOrThrow()
    }

    fun setIllustBookmarkState(illustId: Long, isBookmarked: Boolean) {
        _illustBookmarks.update { it + (illustId to isBookmarked) }
    }

    fun setNovelBookmarkState(novelId: Long, isBookmarked: Boolean) {
        _novelBookmarks.update { it + (novelId to isBookmarked) }
    }

    fun setUserFollowState(userId: Long, isFollowed: Boolean) = relations.follows.initial(userId, isFollowed)

    fun clearSessionOverrides() {
        relations.clear()
        remoteBlocks.clear()
        _sessionResets.update { it + 1 }
        _illustBookmarks.value = emptyMap()
        _novelBookmarks.value = emptyMap()
        _followedUsers.value = emptyMap()
    }

    suspend fun setBookmark(
        novel: Boolean,
        id: Long,
        enabled: Boolean,
        draft: BookmarkDraft,
        previous: Boolean = !enabled,
    ): Result<Unit> = relations.save(id, novel, enabled, draft, { previous }) {
        api.changeBookmark(id, novel, enabled, draft)
    }

    fun submitBatch(
        batch: WorkBatch,
        novel: Boolean,
        action: BatchOperation,
        ids: Set<Long>,
        draft: BookmarkDraft = BookmarkDraft(defaultBookmarkRestrict == PixivConstants.RESTRICT_PRIVATE),
        initial: Map<Long, Boolean?> = emptyMap(),
        onRemaining: (Set<Long>) -> Unit,
        onResult: suspend (BatchResult<Long>) -> Unit,
    ) {
        val overrides = if (novel) novelBookmarks else illustBookmarks
        batch.start(
            ids, action, draft,
            known = { overrides.value[it] ?: initial[it] },
            lookup = { requireNotNull(bookmarkDetail(it, !novel)).is_bookmarked },
            apply = { id, enabled, edit ->
                setBookmark(novel, id, requireNotNull(enabled), edit, previous = action != BatchOperation.ADD).getOrThrow()
            },
            onRemaining = onRemaining, onResult = onResult,
        )
    }

    suspend fun toggleIllustFavorite(
        illustId: Long,
        nowFavorite: Boolean,
        restrict: String = defaultBookmarkRestrict,
        tags: List<String> = emptyList(),
        previous: Boolean = !nowFavorite,
    ): Result<Unit> = setBookmark(
        false, illustId, nowFavorite, BookmarkDraft(restrict == PixivConstants.RESTRICT_PRIVATE, tags), previous,
    )

    suspend fun toggleNovelFavorite(
        novelId: Long,
        nowFavorite: Boolean,
        restrict: String = defaultBookmarkRestrict,
        tags: List<String> = emptyList(),
        previous: Boolean = !nowFavorite,
    ): Result<Unit> = setBookmark(
        true, novelId, nowFavorite, BookmarkDraft(restrict == PixivConstants.RESTRICT_PRIVATE, tags), previous,
    )

    suspend fun toggleFollowUser(
        userId: Long,
        nowFollowed: Boolean,
        restrict: String = PixivConstants.RESTRICT_PUBLIC,
    ): Result<Unit> = relations.follows.change(userId, nowFollowed, restrict == PixivConstants.RESTRICT_PRIVATE) {
        api.changeFollow(userId, nowFollowed, restrict == PixivConstants.RESTRICT_PRIVATE)
    }

    suspend fun toggleMangaWatchlist(seriesId: Long, nowWatchlisted: Boolean) =
        relations.watchlist(false).change(seriesId, nowWatchlisted) { api.changeWatch(seriesId, false, nowWatchlisted) }

    suspend fun toggleNovelWatchlist(seriesId: Long, nowWatchlisted: Boolean) =
        relations.watchlist(true).change(seriesId, nowWatchlisted) { api.changeWatch(seriesId, true, nowWatchlisted) }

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
