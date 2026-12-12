package com.pixiv.reader.core.data

import com.pixiv.api.model.BlockSaveRequest
import com.pixiv.api.model.User
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

class CsrfUnavailableException : IllegalStateException("csrf token unavailable")

class UserRepository @Inject constructor(
    private val client: PixivRepository,
    private val history: BrowseHistoryDao,
) {
    val accountId = client.pixivApi.session.loggedInUid

    suspend fun detail(userId: Long) = client.api.getUserDetail(userId)
    suspend fun followed(userId: Long) = detail(userId).user?.is_followed
    suspend fun blocked(userId: Long) = client.webApi.getWebUserDetail(userId).body?.isBlocking

    suspend fun recordVisit(user: User) = history.replaceTop(
        BrowseHistoryEntity(
            targetType = "user",
            targetId = user.id,
            title = user.name,
            coverUrl = user.profile_image_urls?.best(),
        ),
    )

    suspend fun setBlocked(userId: Long, blocked: Boolean): Result<Unit> {
        val token = client.csrfToken()
        if (token.isNullOrBlank()) return Result.failure(CsrfUnavailableException())
        return try {
            client.webApi.saveBlock(
                token,
                BlockSaveRequest(user_id = userId.toString(), action = if (blocked) "block" else "unblock"),
            )
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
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
