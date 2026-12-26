package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.detail.state.DetailController
import com.pixiv.reader.core.network.feed.UserEntry
import com.pixiv.reader.core.common.model.UserPages
import com.pixiv.reader.shared.Work
import com.pixiv.reader.core.interaction.LocalActions
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.UiMessage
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
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@HiltViewModel
class UserViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    val authors: UserRepository,
    private val series: SeriesRepository,
    records: DownloadRepository,
    private val batchDownloadLauncher: BatchDownloadLauncher,
    private val favoriteActions: FavoriteActions,
    private val userPreferences: UserPreferences,
    val local: LocalActions,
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
    val controls = relationControls(favoriteActions)
    val blocks = favoriteActions.remoteBlocks

    val profile = DetailController<Work>(
        viewModelScope, userId, "user", fetch = authors::profile, project = { it },
        rememberVisit = { authors.recordVisit(it) },
        bind = { work -> if (work != null) favoriteActions.setUserFollowState(userId, work.creator.followed) },
    )

    init {
        viewModelScope.launch { userPreferences.feedFilter.collect(pages::filter) }
        profile.reload()
    }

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
