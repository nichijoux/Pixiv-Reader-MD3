package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.FilterTarget
import kotlinx.coroutines.flow.flowOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.PixivConstants
import com.pixiv.api.Pageable
import com.pixiv.api.model.Illust
import com.pixiv.api.model.MangaSeriesItem
import com.pixiv.api.model.Novel
import com.pixiv.api.model.NovelSeriesItem
import com.pixiv.api.model.UserPreview
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.config.FeedFilter
import com.pixiv.reader.core.common.model.AuthorInfo
import com.pixiv.reader.core.common.model.SeriesDetailInfo
import com.pixiv.reader.core.common.model.UserList
import com.pixiv.reader.core.common.model.UserListRequest
import com.pixiv.reader.core.data.CsrfUnavailableException
import com.pixiv.reader.core.data.DownloadRepository
import com.pixiv.reader.core.data.accepts
import com.pixiv.reader.core.data.authorInfo
import com.pixiv.reader.core.data.SeriesRepository
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.BatchDownloadLauncher
import com.pixiv.reader.core.download.BatchDownloadSpec
import com.pixiv.reader.core.download.BatchStartResult
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.ui.state.PagedState
import com.pixiv.reader.feature.user.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class UserViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val authors: UserRepository,
    private val series: SeriesRepository,
    records: DownloadRepository,
    private val batchDownloadLauncher: BatchDownloadLauncher,
    private val favoriteActions: FavoriteActions,
    private val userPreferences: UserPreferences,
    private val local: LocalActions,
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

    private val _user = MutableStateFlow<AuthorInfo?>(null)
    val user = _user.asStateFlow()
    private var profileJob: Job? = null

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _error = MutableStateFlow<UiMessage?>(null)
    val error: StateFlow<UiMessage?> = _error.asStateFlow()

    private val _followState = MutableStateFlow(ToggleUiState.OFF)
    val followState: StateFlow<ToggleUiState> = _followState.asStateFlow()

    private var active: UserList? = null
    private var rules: FeedFilter? = null

    private val _blockState = MutableStateFlow(ToggleUiState.OFF)
    val blockState: StateFlow<ToggleUiState> = _blockState.asStateFlow()
    private val _canToggleBlock = MutableStateFlow(false)
    val canToggleBlock: StateFlow<Boolean> = _canToggleBlock.asStateFlow()

    val illustPaged = PagedState<Illust>(accepts = { rules?.accepts(it) == true }, keySelector = { it.id })
    val mangaPaged = PagedState<Illust>(accepts = { rules?.accepts(it) == true }, keySelector = { it.id })
    val novelPaged = PagedState<Novel>(accepts = { rules?.accepts(it) == true }, keySelector = { it.id })
    val seriesPaged = PagedState<NovelSeriesItem>(keySelector = { it.id })

    val mangaSeriesPaged = PagedState<MangaSeriesItem>(keySelector = { it.id })
    val relatedUsersPaged = PagedState<UserPreview>(keySelector = { it.user?.id })

    /** 列表项无封面/简介等字段，经 SeriesRepository 批量补齐。 */
    private val _seriesInfos = MutableStateFlow<Map<Long, SeriesDetailInfo>>(emptyMap())
    val seriesInfos: StateFlow<Map<Long, SeriesDetailInfo>> = _seriesInfos.asStateFlow()

    init {
        observeToggle(flowOf(userId), favoriteActions.followStates, _followState)
        observeToggle(flowOf(userId), favoriteActions.remoteBlocks.states, _blockState)
        viewModelScope.launch {
            userPreferences.feedFilter.map { it.withoutNovelLanguage() }.distinctUntilChanged().collect {
                rules = it
                illustPaged.reset()
                mangaPaged.reset()
                novelPaged.reset()
                active?.let { tab -> loadSection(tab) }
            }
        }
        load()
    }

    fun load() {
        if (profileJob?.isActive == true) return
        profileJob = viewModelScope.launch {
            _isLoading.value = true
            _error.value = null
            val connected = favoriteActions.connectionCheck()
            try {
                val response = authors.detail(userId)
                ensureActive()
                if (!connected()) return@launch
                val author = response.user
                _user.value = author?.authorInfo(response.profile)
                if (author == null) return@launch
                _followState.value = favoriteActions.setUserFollowState(userId, author.is_followed == true)
                viewModelScope.launch { if (connected()) runCatching { authors.recordVisit(author) } }
                loadBlockState()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (connected()) _error.value = UiMessage(R.string.user_load_failed, listOf(e.message.orEmpty()))
            } finally {
                _isLoading.value = false
            }
        }
    }

    private fun loadBlockState() {
        if (isSelf || _blockState.value.inFlight) return
        _canToggleBlock.value = false
        viewModelScope.launch {
            val blocked = try {
                favoriteActions.remoteBlocks.load(userId) { authors.blocked(userId) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            if (blocked != null) {
                _blockState.value = blocked
                _canToggleBlock.value = true
            }
        }
    }

    fun selectSection(section: UserSection, manga: Boolean) {
        val list = when (section) {
            UserSection.ILLUST -> UserList.ILLUSTRATIONS
            UserSection.MANGA -> UserList.MANGA
            UserSection.NOVEL -> UserList.NOVELS
            UserSection.SERIES -> if (manga) UserList.MANGA_SERIES else UserList.NOVEL_SERIES
            UserSection.RELATED -> UserList.RELATED
        }
        active = list
        loadSection(list)
    }

    fun retrySection() {
        active?.let { loadSection(it) }
    }

    fun loadMore() {
        active?.let { loadSection(it, more = true) }
    }

    private fun loadSection(list: UserList, more: Boolean = false) {
        if (rules == null || _user.value?.id != userId) return
        val request = UserListRequest(list, userId, authors.accountId)
        viewModelScope.launch {
            suspend fun <T> page(
                state: PagedState<T>,
                fetch: suspend (UserListRequest, String?) -> Pageable<T>,
            ) {
                if (more) state.loadMore()
                else if (state.needsInitialLoad()) state.loadInitial({ fetch(request, null) }, { fetch(request, it) })
            }
            when (list) {
                UserList.ILLUSTRATIONS -> page(illustPaged, authors::artwork)
                UserList.MANGA -> page(mangaPaged, authors::artwork)
                UserList.NOVELS -> page(novelPaged, authors::books)
                UserList.NOVEL_SERIES -> {
                    page(seriesPaged, authors::novelSeries)
                    series.loadNovelInfos(seriesPaged.items.value.map { it.id }, _seriesInfos)
                }
                UserList.MANGA_SERIES -> page(mangaSeriesPaged, authors::mangaSeries)
                UserList.RELATED -> page(relatedUsersPaged, authors::people)
                else -> error("Not a profile section")
            }
        }
    }

    fun toggleFollowRelatedUser(targetUserId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, targetUserId, nowFollowed)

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
        val target = FilterTarget.Author(userId, _user.value?.name)
        val enabled = !isLocalBlocked.value
        viewModelScope.launch {
            try {
                local.filter(target, enabled) ?: return@launch
                val message = if (enabled) R.string.user_local_blocked else R.string.user_local_unblocked
                sendMessage(UiMessage(message, type = MessageType.SUCCESS))
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (error: Exception) {
                sendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(error.message.orEmpty()), MessageType.ERROR))
            }
        }
    }

    fun toggleBlock() {
        if (!_canToggleBlock.value) return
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
        ) { target ->
            favoriteActions.remoteBlocks.change(userId, target) { authors.setBlocked(userId, target).getOrThrow() }
        }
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
