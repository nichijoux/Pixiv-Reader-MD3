package com.pixiv.reader.feature.user.state

import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.PixivConstants
import com.pixiv.reader.core.data.CsrfUnavailableException
import com.pixiv.api.model.Illust
import com.pixiv.api.model.MangaSeriesItem
import com.pixiv.api.model.Novel
import com.pixiv.api.model.NovelSeriesItem
import com.pixiv.api.model.Profile
import com.pixiv.api.model.User
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.data.DownloadRepository
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.BatchDownloadLauncher
import com.pixiv.reader.core.download.BatchDownloadSpec
import com.pixiv.reader.core.download.BatchStartResult
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.data.FeedRepository
import com.pixiv.reader.core.data.SeriesRepository
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.feature.user.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class UserSection(@param:StringRes val labelRes: Int) {
    ILLUST(R.string.user_label_illustrations),
    MANGA(R.string.user_label_manga),
    NOVEL(R.string.user_label_novels),
    SERIES(R.string.user_section_series),
    RELATED(R.string.user_tab_related),
}

@HiltViewModel
class UserViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authors: UserRepository,
    private val feeds: FeedRepository,
    private val series: SeriesRepository,
    records: DownloadRepository,
    private val batchDownloadLauncher: BatchDownloadLauncher,
    private val favoriteActions: FavoriteActions,
    private val userPreferences: UserPreferences,
) : MessageViewModel() {

    private val userId: Long = savedStateHandle.get<Long>("userId") ?: 0L
    val isSelf: Boolean = userId > 0L && userId == authors.accountId

    val isLocalBlocked: StateFlow<Boolean> = userPreferences.blockedUserIds
        .map { userId > 0L && userId in it }
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    /** 按「当前登录账号 + 目标作者」唯一锁键观察，严格隔离多账号批次互不挡路。 */
    val activeBatch: StateFlow<BatchDownloadEntity?> =
        records.activeBatch(userId).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _user = MutableStateFlow<User?>(null)
    val user: StateFlow<User?> = _user.asStateFlow()

    private val _profile = MutableStateFlow<Profile?>(null)
    val profile: StateFlow<Profile?> = _profile.asStateFlow()

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<UiMessage?>(null)
    val error: StateFlow<UiMessage?> = _error.asStateFlow()

    private val _followState = MutableStateFlow(ToggleUiState.OFF)
    val followState: StateFlow<ToggleUiState> = _followState.asStateFlow()

    private val _section = MutableStateFlow(UserSection.ILLUST)
    val section: StateFlow<UserSection> = _section.asStateFlow()

    private val _blockState = MutableStateFlow(ToggleUiState.OFF)
    val blockState: StateFlow<ToggleUiState> = _blockState.asStateFlow()
    private val _canToggleBlock = MutableStateFlow(false)
    val canToggleBlock: StateFlow<Boolean> = _canToggleBlock.asStateFlow()

    val illustPaged = PagedState<Illust>(keySelector = { it.id })
    val mangaPaged = PagedState<Illust>(keySelector = { it.id })
    val novelPaged = PagedState<Novel>(keySelector = { it.id })
    val seriesPaged = PagedState<NovelSeriesItem>(keySelector = { it.id })

    val mangaSeriesPaged = PagedState<MangaSeriesItem>(keySelector = { it.id })
    val relatedUsersPaged = PagedState<UserPreview>(keySelector = { it.user?.id })

    /** 列表项无封面/简介等字段，经 SeriesRepository 批量补齐。 */
    private val _seriesInfos = MutableStateFlow<Map<Long, SeriesDetailInfo>>(emptyMap())
    val seriesInfos: StateFlow<Map<Long, SeriesDetailInfo>> = _seriesInfos.asStateFlow()

    init {
        // 跨页面关注覆盖流：列表卡片/详情页切换关注后，本页即时响应。
        viewModelScope.launch {
            favoriteActions.followedUsers
                .map { it[userId] }
                .distinctUntilChanged()
                .collect { followed ->
                    if (followed != null && !_followState.value.inFlight && _followState.value.isOn != followed) {
                        _followState.value = if (followed) ToggleUiState.ON else ToggleUiState.OFF
                    }
                }
        }
        load()
    }

    fun load() {
        viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            runCatching { authors.detail(userId) }
                .onSuccess { resp ->
                    _user.value = resp.user
                    _profile.value = resp.profile
                    val followed = resp.user?.is_followed == true
                    _followState.value = if (followed) ToggleUiState.ON else ToggleUiState.OFF
                    favoriteActions.setUserFollowState(userId, followed)
                    resp.user?.let { user -> viewModelScope.launch { runCatching { authors.recordVisit(user) } } }
                    loadSection(_section.value)
                    loadBlockState()
                }
                .onFailure {
                    if (it is CancellationException) throw it
                    _error.value = UiMessage(R.string.user_load_failed, listOf(it.message ?: ""))
                }
            _isLoading.value = false
        }
    }

    private var blockRevision = 0

    private fun loadBlockState() {
        if (isSelf || _blockState.value.inFlight) return
        _canToggleBlock.value = false
        val revision = ++blockRevision
        viewModelScope.launch {
            val blocked = try {
                authors.blocked(userId)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (blocked != null && revision == blockRevision) {
                _blockState.value = ToggleUiState.from(blocked)
                _canToggleBlock.value = true
            }
        }
    }

    fun selectSection(section: UserSection) {
        if (_section.value == section) return
        _section.value = section
        if (!hasLoaded(section)) loadSection(section)
    }

    private fun hasLoaded(section: UserSection): Boolean = when (section) {
        UserSection.ILLUST -> illustPaged.items.value.isNotEmpty() || illustPaged.isLoading.value
        UserSection.MANGA -> mangaPaged.items.value.isNotEmpty() || mangaPaged.isLoading.value
        UserSection.NOVEL -> novelPaged.items.value.isNotEmpty() || novelPaged.isLoading.value
        UserSection.SERIES -> seriesPaged.items.value.isNotEmpty() || seriesPaged.isLoading.value
        UserSection.RELATED -> relatedUsersPaged.items.value.isNotEmpty() || relatedUsersPaged.isLoading.value
    }

    private fun loadSection(section: UserSection) {
        viewModelScope.launch {
            when (section) {
                UserSection.ILLUST -> illustPaged.loadInitial(
                    fetch = { authors.illustrations(userId) },
                    fetchNext = feeds::nextIllusts,
                )
                UserSection.MANGA -> mangaPaged.loadInitial(
                    fetch = { authors.manga(userId) },
                    fetchNext = feeds::nextIllusts,
                )
                UserSection.NOVEL -> novelPaged.loadInitial(
                    fetch = { authors.novels(userId) },
                    fetchNext = feeds::nextNovels,
                )
                UserSection.SERIES -> {
                    seriesPaged.loadInitial(
                        fetch = { authors.novelSeries(userId) },
                        fetchNext = authors::nextNovelSeries,
                    )
                    loadSeriesInfos(seriesPaged.items.value.map { it.id })
                    // 漫画系列随系列分区首载一起拉取（漫画段切换零等待）
                    loadMangaSeries()
                }
                UserSection.RELATED -> relatedUsersPaged.loadInitial(
                    fetch = { authors.related(userId) },
                    fetchNext = authors::nextUsers,
                )
            }
        }
    }

    private fun loadMangaSeries() {
        if (mangaSeriesPaged.items.value.isNotEmpty() || mangaSeriesPaged.isLoading.value) return
        viewModelScope.launch {
            mangaSeriesPaged.loadInitial(
                fetch = { authors.mangaSeries(userId) },
                fetchNext = authors::nextMangaSeries,
            )
        }
    }

    fun retryMangaSeries() {
        viewModelScope.launch {
            mangaSeriesPaged.reset()
            mangaSeriesPaged.loadInitial(
                fetch = { authors.mangaSeries(userId) },
                fetchNext = authors::nextMangaSeries,
            )
        }
    }

    fun loadMoreMangaSeries() {
        viewModelScope.launch { mangaSeriesPaged.loadMore() }
    }

    fun retryRelatedUsers() {
        viewModelScope.launch {
            relatedUsersPaged.reset()
            relatedUsersPaged.loadInitial(
                fetch = { authors.related(userId) },
                fetchNext = authors::nextUsers,
            )
        }
    }

    fun toggleFollowRelatedUser(targetUserId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, targetUserId, nowFollowed)

    fun loadMore() {
        viewModelScope.launch {
            when (_section.value) {
                UserSection.ILLUST -> illustPaged.loadMore()
                UserSection.MANGA -> mangaPaged.loadMore()
                UserSection.NOVEL -> novelPaged.loadMore()
                UserSection.SERIES -> {
                    seriesPaged.loadMore()
                    loadSeriesInfos(seriesPaged.items.value.map { it.id })
                }
                UserSection.RELATED -> relatedUsersPaged.loadMore()
            }
        }
    }

    private fun loadSeriesInfos(seriesIds: List<Long>) {
        viewModelScope.launch { series.loadNovelInfos(seriesIds, _seriesInfos) }
    }

    /**
     * [ToggleUiState] 进行中保留旧文案、禁用防连点，失败回滚；私密关注成功时单独提示，让用户确认生效路径。
     */
    fun toggleFollow(restrict: String = PixivConstants.RESTRICT_PUBLIC) {
        if (restrict == PixivConstants.RESTRICT_PRIVATE && _followState.value.isOn) return
        runToggle(
            _followState,
            if (restrict == PixivConstants.RESTRICT_PRIVATE) {
                CoreR.string.core_msg_followed_private
            } else {
                CoreR.string.core_msg_followed
            },
            CoreR.string.core_msg_unfollowed,
        ) { favoriteActions.toggleFollowUser(userId, it, restrict) }
    }

    fun toggleLocalBlock() {
        if (userId <= 0L || isSelf) return
        val currentlyBlocked = isLocalBlocked.value
        val displayName = _user.value?.name
        viewModelScope.launch {
            if (currentlyBlocked) {
                userPreferences.removeBlockedUser(userId)
                sendMessage(UiMessage(R.string.user_local_unblocked, type = MessageType.SUCCESS))
            } else {
                userPreferences.addBlockedUser(userId, displayName)
                sendMessage(UiMessage(R.string.user_local_blocked, type = MessageType.SUCCESS))
            }
        }
    }

    fun toggleBlock() {
        if (!_canToggleBlock.value) return
        blockRevision++
        runToggle(
            _blockState,
            R.string.user_blocked,
            R.string.user_unblocked_user,
            failedMessage = { e ->
                if (e is CsrfUnavailableException) {
                    _canToggleBlock.value = false
                    UiMessage(R.string.user_csrf_unavailable, type = MessageType.ERROR)
                } else {
                    UiMessage(R.string.user_block_failed, type = MessageType.ERROR)
                }
            },
        ) { target -> authors.setBlocked(userId, target) }
    }

    fun toggleIllustFavorite(illustId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleIllustFavoriteSilent(viewModelScope, illustId, nowFavorite)

    fun toggleNovelFavorite(novelId: Long, nowFavorite: Boolean) =
        favoriteActions.toggleNovelFavoriteSilent(viewModelScope, novelId, nowFavorite)

    fun startBatchDownload(
        spec: BatchDownloadSpec,
        onQueued: () -> Unit = {},
    ) {
        viewModelScope.launch {
            when (val result = batchDownloadLauncher.start(spec)) {
                is BatchStartResult.Started -> {
                    sendMessage(UiMessage(R.string.batch_download_started, type = MessageType.SUCCESS))
                    onQueued()
                }
                is BatchStartResult.AlreadyActive -> {
                    sendMessage(UiMessage(R.string.batch_download_already_active))
                    onQueued()
                }
                BatchStartResult.NotLoggedIn -> {
                    sendMessage(UiMessage(R.string.batch_download_not_logged_in, type = MessageType.ERROR))
                }
                BatchStartResult.EmptySelection -> {
                    sendMessage(UiMessage(R.string.batch_download_empty_selection, type = MessageType.ERROR))
                }
                is BatchStartResult.Failed -> {
                    sendMessage(
                        UiMessage(
                            R.string.batch_download_start_failed,
                            listOf(result.reason),
                            type = MessageType.ERROR,
                        ),
                    )
                }
            }
        }
    }

}
