package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.detail.state.DetailController
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.common.model.UserPages
import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.FilterTarget
import kotlinx.coroutines.flow.flowOf
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.api.PixivConstants
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.data.CsrfUnavailableException
import com.pixiv.reader.core.data.DownloadRepository
import com.pixiv.reader.core.data.SeriesRepository
import com.pixiv.reader.core.data.UserRepository
import com.pixiv.reader.core.database.entity.BatchDownloadEntity
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.download.BatchDownloadLauncher
import com.pixiv.reader.core.download.BatchDownloadSpec
import com.pixiv.reader.core.download.BatchStartResult
import com.pixiv.reader.core.network.favorite.FavoriteActions
import com.pixiv.reader.core.ui.state.MessageViewModel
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

    val pages = UserPages(
        viewModelScope, userId, authors.accountId, UserEntry::work,
        fetch = { request, cursor -> authors.entries(request, cursor, ::UserEntry) },
        enrich = { ids, target -> series.loadNovelInfos(ids, target) },
        initialFilter = null,
    )
    private val _followState = MutableStateFlow(ToggleUiState.OFF)
    val followState: StateFlow<ToggleUiState> = _followState.asStateFlow()

    private val _blockState = MutableStateFlow(ToggleUiState.OFF)
    val blockState: StateFlow<ToggleUiState> = _blockState.asStateFlow()
    private val _canToggleBlock = MutableStateFlow(false)
    val canToggleBlock: StateFlow<Boolean> = _canToggleBlock.asStateFlow()

    val profile = DetailController<Work>(
        viewModelScope, userId, "user", fetch = authors::profile, project = { it },
        rememberVisit = { authors.recordVisit(it) },
        bind = { work ->
            if (work != null) {
                _followState.value = favoriteActions.setUserFollowState(userId, work.creator.followed)
                loadBlockState()
            }
        },
    )

    init {
        observeToggle(flowOf(userId), favoriteActions.followStates, _followState)
        observeToggle(flowOf(userId), favoriteActions.remoteBlocks.states, _blockState)
        viewModelScope.launch { userPreferences.feedFilter.collect(pages::filter) }
        profile.reload()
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

    fun toggleFollowRelatedUser(targetUserId: Long, nowFollowed: Boolean) =
        favoriteActions.toggleFollowUserSilent(viewModelScope, targetUserId, nowFollowed)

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
        val target = FilterTarget.Author(userId, profile.state.value.work?.title)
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
