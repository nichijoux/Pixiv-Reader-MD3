package com.pixiv.reader.feature.follow.state

import com.pixiv.reader.feature.follow.data.FollowRows
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.feature.follow.data.FollowAuthors
import com.pixiv.reader.core.ui.state.pageBatch
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.config.FollowSortMode
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.feature.follow.data.FollowSession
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
        userPreferences.settings.map { it.followSort }.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), FollowSortMode.FOLLOW_TIME,
        )

    val rows = FollowRows(UserEntry::work)
    val session = FollowSession(
        launch = { task -> viewModelScope.launch { task() } },
        create = { author, rules ->
            rows.timeline(author, rules) { query, cursor -> feeds.following(query, loggedInUid, cursor) }
        },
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
}
