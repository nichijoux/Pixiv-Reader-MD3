package com.pixiv.reader.core.data

import com.pixiv.reader.core.network.session.PixivWebSession
import com.pixiv.api.model.BlockSaveRequest
import com.pixiv.api.model.WebResponse
import com.pixiv.api.network.PixivWebApi
import kotlinx.coroutines.CancellationException

class WebUserBlocks(private val session: () -> PixivWebSession) : UserBlocks {
    override suspend fun isUserBlocked(id: Long) = session().request { readUserBlock(it, id) }

    override suspend fun changeUserBlock(id: Long, blocked: Boolean) {
        session().request { submitUserBlock(it, id, blocked, ::saveBlock) }.getOrThrow()
    }
}

private suspend fun PixivWebApi.readUserBlock(token: String?, uid: Long): Boolean? {
    if (token.isNullOrBlank()) return null
    return getWebUserDetail(uid).takeIf { it.error == false }?.body?.isBlocking
}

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
