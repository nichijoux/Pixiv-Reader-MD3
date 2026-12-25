package com.pixiv.reader.feature.follow.state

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
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.data.accepts
import com.pixiv.reader.core.data.HomeFeed
import com.pixiv.reader.feature.follow.data.FollowFeedItem
import com.pixiv.reader.feature.follow.data.FollowFeedMerger
import com.pixiv.reader.feature.follow.data.FollowStream
import com.pixiv.reader.feature.follow.data.FollowTimeline
import com.pixiv.reader.feature.follow.data.FollowType
import com.pixiv.reader.feature.follow.data.FollowUserSorter
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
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

    // 跨页重复 ID 会让列表撞 key 崩溃；用户预览无 user 时返回 null（不参与去重）
    val usersPaged = PagedState<UserPreview>(keySelector = { it.user?.id })

    /** 与「我的」页浏览设置共用同一偏好。 */
    val followSortMode: StateFlow<FollowSortMode> =
        userPreferences.followSortMode.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5000), FollowSortMode.FOLLOW_TIME,
        )

    val users: StateFlow<List<UserPreview>> =
        combine(usersPaged.items, followSortMode) { list, mode ->
            FollowUserSorter.sort(list, mode)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val active = MutableStateFlow<FollowTimeline<Illust, Novel, FollowFeedItem>?>(null)
    val timeline = active.asStateFlow()
    private var global: FollowTimeline<Illust, Novel, FollowFeedItem>? = null
    private var loading: Job? = null
    private var rules: FeedFilter? = null

    private val _selectedUserId = MutableStateFlow<Long?>(null)
    val selectedUserId: StateFlow<Long?> = _selectedUserId.asStateFlow()

    /** 左列关注画师可见性：`"public"` 公开关注 / `"private"` 悄悄关注。 */
    private val _followRestrict = MutableStateFlow("public")
    val followRestrict: StateFlow<String> = _followRestrict.asStateFlow()

    init {
        if (loggedInUid > 0L) {
            loadUsers()
            viewModelScope.launch {
                userPreferences.feedFilter.map { it.withoutNovelLanguage() }.distinctUntilChanged().collect {
                    rules = it
                    global = null
                    show(_selectedUserId.value)
                }
            }
        }
    }

    private fun loadUsers() {
        val restrict = _followRestrict.value
        viewModelScope.launch {
            if (restrict == _followRestrict.value) {
                val request = UserListRequest(UserList.FOLLOWING, loggedInUid, loggedInUid, restrict == "private")
                usersPaged.loadInitial({ authors.people(request, null) }, { authors.people(request, it) })
            }
        }
    }

    private fun timeline(uid: Long?, rules: FeedFilter): FollowTimeline<Illust, Novel, FollowFeedItem> {
        fun images(manga: Boolean) = FollowStream<Illust>(
            Illust::id, { it.id > 0 && (uid == null || it.user?.id == uid) && rules.accepts(it) },
        ) { cursor ->
            val page = when {
                uid != null -> authors.artwork(
                    UserListRequest(if (manga) UserList.MANGA else UserList.ILLUSTRATIONS, uid, loggedInUid), cursor,
                )
                cursor != null -> feeds.nextIllusts(cursor)
                else -> feeds.home(HomeFeed.FOLLOW)
            }
            page.items.orEmpty().filterNotNull() to page.nextPageUrl
        }
        val books = FollowStream<Novel>(
            Novel::id, { it.id > 0 && (uid == null || it.user?.id == uid) && rules.accepts(it) },
        ) { cursor ->
            val page = when {
                uid != null -> authors.books(UserListRequest(UserList.NOVELS, uid, loggedInUid), cursor)
                cursor != null -> feeds.nextNovels(cursor)
                else -> feeds.novels(NovelChannel.FOLLOW, includePrivate = true)
            }
            page.items.orEmpty().filterNotNull() to page.nextPageUrl
        }
        return FollowTimeline(images(false), books, uid?.let { images(true) }, FollowFeedMerger::merge)
    }

    private fun show(uid: Long?) {
        val filter = rules ?: return
        loading?.cancel()
        val current = if (uid == null) {
            global?.takeUnless { it.state.value.busy } ?: timeline(null, filter).also { global = it }
        } else timeline(uid, filter)
        active.value = current
        if (!current.state.value.loaded) request(FollowType.ALL)
    }

    fun request(type: FollowType, refresh: Boolean = false) {
        val current = active.value ?: return
        if (loading?.isActive == true) return
        loading = viewModelScope.launch { current.load(type, refresh) }
    }

    fun toggleFollowRestrict() {
        val next = if (_followRestrict.value == "public") "private" else "public"
        _followRestrict.value = next
        if (_selectedUserId.value != null) {
            selectUser(null)
        }
        usersPaged.reset()
        loadUsers()
    }

    fun selectUser(userId: Long?) {
        if (_selectedUserId.value == userId) return
        _selectedUserId.value = userId
        show(userId)
    }

    fun loadMoreUsers() {
        if (!usersPaged.hasPage.value && usersPaged.error.value != null) loadUsers()
        else viewModelScope.launch { usersPaged.loadMore() }
    }

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleIllustFavoriteSilent(viewModelScope, illustId, nowFavorite)

    fun toggleNovelFavorite(novelId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleNovelFavoriteSilent(viewModelScope, novelId, nowFavorite)
}
