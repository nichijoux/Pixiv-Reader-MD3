package com.pixiv.reader.feature.discover.state

import com.pixiv.reader.shared.Query
import com.pixiv.reader.shared.Feed
import com.pixiv.reader.shared.window
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.common.model.FeedChannel
import com.pixiv.reader.core.common.model.PageController
import com.pixiv.reader.core.network.session.PixivRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

@HiltViewModel
class UserRankingViewModel @Inject constructor(
    private val pixivRepository: PixivRepository,
) : androidx.lifecycle.ViewModel() {

    val users = FeedChannel(PageController<UserEntry>(keyOf = { it.work.id })) {
        pixivRepository.catalog.fetch(Query(Feed.USER_RANK), it).window()
    }
}
