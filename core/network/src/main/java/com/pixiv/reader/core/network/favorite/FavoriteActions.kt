package com.pixiv.reader.core.network.favorite

import com.pixiv.reader.shared.Work
import com.pixiv.reader.shared.bookmarkWork
import com.pixiv.reader.core.common.model.selectState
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
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import javax.inject.Singleton

/** 切换账号时由 SessionRepository 一并清空收藏、关注与两类追更状态。 */
@Singleton
class FavoriteActions private constructor(
    private val currentApi: () -> AppRequests,
    version: () -> InteractionVersion,
    private val uid: () -> Long = { 0L },
) : WorkRelations(version, PixivRelations(currentApi)) {
    internal constructor(api: AppApi) : this({ AppRequests(api) }, { InteractionVersion(0, Unit) })
    @Inject constructor(pixivRepository: PixivRepository) :
        this({ pixivRepository.request }, pixivRepository::interactionVersion, { pixivRepository.pixivApi.session.loggedInUid })

    private val _sessionResets = MutableStateFlow(0L)
    val sessionResets = _sessionResets.asStateFlow()
    suspend fun tags(novel: Boolean, privateOnly: Boolean): List<String> {
        val owner = uid()
        return if (owner <= 0L) emptyList() else currentApi().bookmarkTagNames(owner, novel, privateOnly)
    }

    /** 全局一键收藏默认可见性（由应用层随 UserPreferences 同步更新）。 */
    @Volatile
    var defaultBookmarkRestrict: String = PixivConstants.RESTRICT_PUBLIC

    val defaultPrivate get() = defaultBookmarkRestrict == PixivConstants.RESTRICT_PRIVATE
    val remoteBlocks = RemoteBlocks(version)
    val followedUsers = followStates.selectState { rows -> rows.mapValues { it.value.isOn } }
    val illustBookmarks = bookmarkValues("illust:")
    val novelBookmarks = bookmarkValues("novel:")

    private fun bookmarkValues(prefix: String) = marks.selectState { rows ->
        buildMap<Long, Boolean> {
            rows.forEach { (key, mark) ->
                if (key.startsWith(prefix)) mark.enabled?.let { put(key.substringAfter(':').toLong(), it) }
            }
        }
    }

    suspend fun bookmarkDetail(id: Long, illust: Boolean): BookmarkDetail? = currentApi().readBookmark(id, !illust)

    suspend fun bookmarkFromRecord(work: Work) = bookmarkStored(work, defaultPrivate) { uid() > 0L }

    fun setIllustBookmarkState(illustId: Long, isBookmarked: Boolean) =
        initial(bookmarkWork(illustId, false), isBookmarked)

    fun setNovelBookmarkState(novelId: Long, isBookmarked: Boolean) =
        initial(bookmarkWork(novelId, true), isBookmarked)

    fun setUserFollowState(userId: Long, isFollowed: Boolean) = follows.initial(userId, isFollowed)

    fun clearSessionOverrides() {
        clear()
        remoteBlocks.clear()
        _sessionResets.update { it + 1 }
    }

    suspend fun toggleIllustFavorite(
        illustId: Long,
        nowFavorite: Boolean,
        restrict: String = defaultBookmarkRestrict,
        tags: List<String> = emptyList(),
        previous: Boolean = !nowFavorite,
    ): Result<Unit> = save(
        bookmarkWork(illustId, false), nowFavorite, BookmarkDraft(restrict == PixivConstants.RESTRICT_PRIVATE, tags), previous,
    )

    suspend fun toggleNovelFavorite(
        novelId: Long,
        nowFavorite: Boolean,
        restrict: String = defaultBookmarkRestrict,
        tags: List<String> = emptyList(),
        previous: Boolean = !nowFavorite,
    ): Result<Unit> = save(
        bookmarkWork(novelId, true), nowFavorite, BookmarkDraft(restrict == PixivConstants.RESTRICT_PRIVATE, tags), previous,
    )

    suspend fun toggleFollowUser(
        userId: Long,
        nowFollowed: Boolean,
        restrict: String = PixivConstants.RESTRICT_PUBLIC,
    ): Result<Unit> = follow(userId, nowFollowed, restrict == PixivConstants.RESTRICT_PRIVATE)

    suspend fun toggleMangaWatchlist(seriesId: Long, nowWatchlisted: Boolean) =
        watch(seriesId, false, nowWatchlisted)

    suspend fun toggleNovelWatchlist(seriesId: Long, nowWatchlisted: Boolean) =
        watch(seriesId, true, nowWatchlisted)

    fun toggleIllustFavoriteSilent(scope: CoroutineScope, illustId: Long, nowFavorite: Boolean) =
        launchWrite(scope) { toggleIllustFavorite(illustId, nowFavorite) }

    fun toggleNovelFavoriteSilent(scope: CoroutineScope, novelId: Long, nowFavorite: Boolean) =
        launchWrite(scope) { toggleNovelFavorite(novelId, nowFavorite) }

    fun toggleFollowUserSilent(scope: CoroutineScope, userId: Long, nowFollowed: Boolean) {
        if (followStates.value[userId]?.inFlight != true) launchWrite(scope) { toggleFollowUser(userId, nowFollowed) }
    }
}
