package com.pixiv.reader.core.data

import com.pixiv.api.model.BlockSaveRequest
import com.pixiv.api.model.User
import com.pixiv.api.model.WebResponse
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject
import kotlinx.coroutines.CancellationException

class CsrfUnavailableException : IllegalStateException("csrf token unavailable")

internal suspend fun submitUserBlock(
    token: String?,
    userId: Long,
    blocked: Boolean,
    send: suspend (String, BlockSaveRequest) -> WebResponse<Any>,
): Result<Unit> {
    if (token.isNullOrBlank()) return Result.failure(CsrfUnavailableException())
    return try {
        val response = send(
            token,
            BlockSaveRequest(user_id = userId.toString(), action = if (blocked) "block" else "unblock"),
        )
        // HTTP 200 也可能是业务失败，缺失结果不能提交乐观状态。
        check(response.error == false) { "Block change not confirmed" }
        Result.success(Unit)
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.failure(e)
    }
}

class UserRepository @Inject constructor(
    private val client: PixivRepository,
    private val history: BrowseHistoryDao,
) {
    val accountId = client.pixivApi.session.loggedInUid

    suspend fun detail(userId: Long) = client.api.getUserDetail(userId)
    suspend fun followed(userId: Long) = detail(userId).user?.is_followed
    suspend fun blocked(userId: Long): Boolean? {
        if (client.csrfToken().isNullOrBlank()) return null
        val response = client.webApi.getWebUserDetail(userId)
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
        submitUserBlock(client.csrfToken(), userId, blocked, client.webApi::saveBlock)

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
