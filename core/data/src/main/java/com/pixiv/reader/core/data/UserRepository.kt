package com.pixiv.reader.core.data

import com.pixiv.reader.core.network.feed.userEntries
import com.pixiv.reader.shared.Work
import com.pixiv.api.model.Illust
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.core.network.feed.userPeople
import com.pixiv.reader.core.network.feed.userProfile
import com.pixiv.reader.core.database.dao.BrowseHistoryDao
import com.pixiv.reader.core.database.entity.BrowseHistoryEntity
import com.pixiv.reader.core.network.session.PixivRepository
import javax.inject.Inject

class UserRepository @Inject constructor(
    private val client: PixivRepository,
    private val history: BrowseHistoryDao,
) : UserBlocks by WebUserBlocks({ client.web }) {
    val accountId = client.pixivApi.session.loggedInUid

    suspend fun profile(userId: Long) = detail(userId).profileWork()
    suspend fun detail(userId: Long) = client.request { userProfile(userId) }
    suspend fun followed(userId: Long) = detail(userId).user?.is_followed

    suspend fun recordVisit(user: Work) = history.replaceTop(
        BrowseHistoryEntity(
            targetType = "user",
            targetId = user.id,
            title = user.title,
            coverUrl = user.cover,
        ),
    )

    suspend fun people(request: UserListRequest, cursor: String?) = client.request { userPeople(request, cursor) }
    suspend fun <T : Any> entries(request: UserListRequest, cursor: String?, row: (Work, Illust?) -> T) =
        client.request { userEntries(request, cursor, row) }
}
