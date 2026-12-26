package com.pixiv.reader.feature.follow.state

import com.pixiv.reader.core.common.model.userRequest
import com.pixiv.reader.feature.follow.data.FollowAuthors
import com.pixiv.reader.feature.follow.data.followingTimeline
import com.pixiv.reader.core.ui.state.pageBatch
import com.pixiv.reader.shared.Query
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.Illust
import com.pixiv.api.model.Novel
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.config.NovelChannel
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.data.accepts
import com.pixiv.reader.core.data.HomeFeed
import com.pixiv.reader.feature.follow.data.FollowFeedItem
import com.pixiv.reader.feature.follow.data.FollowFeedMerger
import com.pixiv.reader.feature.follow.data.FollowStream
import com.pixiv.reader.feature.follow.data.FollowSession
import com.pixiv.reader.feature.follow.data.FollowTimeline
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 关注页 ViewModel：左列关注用户 + 右列混合动态流。单用户模式走该用户全部作品三流，
 * 而非在关注新作品流里过滤——官方 follow 流只含最近发布过新作品的用户，长期未更新作者必然为空。
 */
@HiltViewModel
class FollowViewModel @Inject constructor(
    private val authors: UserRepository,
    private val feeds: FeedRepository,
    userPreferences: UserPreferences,
    private val favoriteActions: FavoriteActions,
) : ViewModel() {

    private val loggedInUid: Long = authors.accountId

    val people = FollowAuthors<UserPreview>(
        launch = { task -> viewModelScope.launch { task() } }, id = { it.user?.id },
        fetch = { hidden, cursor ->
            val request = UserListRequest(UserList.FOLLOWING, loggedInUid, loggedInUid, hidden)
            authors.people(request, cursor).pageBatch()
        },
    )

    /** 与「我的」页浏览设置共用同一偏好。 */
    val followSortMode: StateFlow<FollowSortMode> =
        userPreferences.followSortMode.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), FollowSortMode.FOLLOW_TIME,
        )

    val session = FollowSession(
        launch = { task -> viewModelScope.launch { task() } },
        create = ::newTimeline,
        authorLimit = 0,
    )
    init {
        if (loggedInUid > 0L) {
            people.select()
            viewModelScope.launch {
                userPreferences.feedFilter.map { it.withoutNovelLanguage() }.distinctUntilChanged().collect {
                    session.select(session.selectedUserId.value, it)
                }
            }
        }
    }

    private fun newTimeline(uid: Long?, rules: FeedFilter): FollowTimeline<Illust, Novel, FollowFeedItem> {
        fun images(query: Query) = FollowStream<Illust>(
            Illust::id, { it.id > 0 && (uid == null || it.user?.id == uid) && rules.accepts(it) },
        ) { cursor ->
            val page = when {
                uid != null -> authors.artwork(requireNotNull(query.userRequest(loggedInUid)), cursor)
                else -> feeds.home(HomeFeed.FOLLOW, cursor)
            }
            page.items.orEmpty().filterNotNull() to page.nextPageUrl
        }
        fun books(query: Query) = FollowStream<Novel>(
            Novel::id, { it.id > 0 && (uid == null || it.user?.id == uid) && rules.accepts(it) },
        ) { cursor ->
            val page = when {
                uid != null -> authors.books(requireNotNull(query.userRequest(loggedInUid)), cursor)
                else -> feeds.novels(NovelChannel.FOLLOW, cursor, includePrivate = true)
            }
            page.items.orEmpty().filterNotNull() to page.nextPageUrl
        }
        return followingTimeline(uid, ::images, ::books, FollowFeedMerger::merge)
    }

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleIllustFavoriteSilent(viewModelScope, illustId, nowFavorite)

    fun toggleNovelFavorite(novelId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleNovelFavoriteSilent(viewModelScope, novelId, nowFavorite)
}
