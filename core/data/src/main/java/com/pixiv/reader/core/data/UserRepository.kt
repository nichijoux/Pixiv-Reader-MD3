package com.pixiv.reader.core.data

import kotlinx.coroutines.CancellationException
import com.pixiv.api.model.User
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject

class UserRepository @Inject constructor(
    private val client: PixivRepository,
    private val history: BrowseHistoryDao,
) {
    val accountId = client.pixivApi.session.loggedInUid

    suspend fun detail(userId: Long) = client.api.getUserDetail(userId)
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

    suspend fun following(restrict: String) = client.api.getFollowingUsers(accountId, restrict, null)
    suspend fun related(id: Long) = client.api.getRelatedUsers(id)
    suspend fun nextUsers(url: String) = client.api.getNextUsers(url)
    suspend fun illustrations(id: Long) = client.api.getUserIllusts(id, "illust")
    suspend fun manga(id: Long) = client.api.getUserIllusts(id, "manga")
    suspend fun novels(id: Long) = client.api.getUserNovels(id)
    suspend fun novelSeries(id: Long) = client.api.getUserNovelSeries(id)
    suspend fun nextNovelSeries(url: String) = client.api.getNextNovelSeries(url)
    suspend fun mangaSeries(id: Long) = client.api.getUserIllustSeries(id)
    suspend fun nextMangaSeries(url: String) = client.api.getNextMangaSeries(url)
}
