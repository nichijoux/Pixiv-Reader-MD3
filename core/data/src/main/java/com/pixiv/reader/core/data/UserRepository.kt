package com.pixiv.reader.core.data

import kotlinx.coroutines.CancellationException
import com.pixiv.api.model.User
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.core.network.feed.userArtwork
import com.pixiv.reader.core.network.feed.userBooks
import com.pixiv.reader.core.network.feed.userMangaSeries
import com.pixiv.reader.core.network.feed.userNovelSeries
import com.pixiv.reader.core.network.feed.userPeople
import com.pixiv.reader.core.network.feed.userProfile
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject

class UserRepository @Inject constructor(
    private val client: PixivRepository,
    private val history: BrowseHistoryDao,
) {
    val accountId = client.pixivApi.session.loggedInUid

    suspend fun detail(userId: Long) = client.api.userProfile(userId)
    suspend fun followed(userId: Long) = detail(userId).user?.is_followed
    suspend fun blocked(userId: Long): Boolean? {
        if (client.csrfToken().isNullOrBlank()) return null
        val response = withWebSession { client.webApi.getWebUserDetail(userId) }
        return response.takeIf { it.error == false }?.body?.isBlocking
    }

    suspend fun recordVisit(user: User) = history.replaceTop(
        BrowseHistoryEntity(
            targetType = "user",
            targetId = user.id,
            title = user.name,
            coverUrl = user.profile_image_urls?.best(),
        ),
    )

    suspend fun setBlocked(userId: Long, blocked: Boolean): Result<Unit> =
        withWebSession { submitUserBlock(client.csrfToken(), userId, blocked, client.webApi::saveBlock) }

    private suspend fun <T> withWebSession(call: suspend () -> T): T {
        val api = client.pixivApi
        val generation = api.session.snapshot().generation
        val cookie = api.session.cookie()
        val result = call()
        if (api !== client.pixivApi || generation != api.session.snapshot().generation || cookie != api.session.cookie()) {
            throw CancellationException("Web session changed")
        }
        return result
    }

    suspend fun artwork(request: UserListRequest, cursor: String?) = client.api.userArtwork(request, cursor)
    suspend fun books(request: UserListRequest, cursor: String?) = client.api.userBooks(request, cursor)
    suspend fun people(request: UserListRequest, cursor: String?) = client.api.userPeople(request, cursor)
    suspend fun novelSeries(request: UserListRequest, cursor: String?) = client.api.userNovelSeries(request, cursor)
    suspend fun mangaSeries(request: UserListRequest, cursor: String?) = client.api.userMangaSeries(request, cursor)
}
