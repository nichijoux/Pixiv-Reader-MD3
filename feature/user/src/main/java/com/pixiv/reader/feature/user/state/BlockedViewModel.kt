package com.pixiv.reader.feature.user.state

import com.pixiv.reader.core.interaction.LocalActions
import com.pixiv.reader.core.interaction.FilterTarget
import com.pixiv.reader.core.network.favorite.FavoriteActions
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.MuteTag
import com.pixiv.api.model.MuteUser
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.ui.state.MessageViewModel
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.feature.user.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 服务端静音列表（getMutedHistory）与网页拉黑不是同一操作，仅展示；本地过滤由 UserPreferences 管理。
 * 服务端异步加载不阻塞本地规则展示；本地移除与清空支持短时撤销恢复。
 */
@HiltViewModel
class BlockedViewModel @Inject constructor(
    private val pixivRepository: PixivRepository,
    private val userPreferences: UserPreferences,
    private val local: LocalActions,
    private val favorites: FavoriteActions,
) : MessageViewModel() {

    private val _mutedUsers = MutableStateFlow<List<MuteUser>>(emptyList())
    val mutedUsers: StateFlow<List<MuteUser>> = _mutedUsers.asStateFlow()

    private val _mutedTags = MutableStateFlow<List<MuteTag>>(emptyList())
    val mutedTags: StateFlow<List<MuteTag>> = _mutedTags.asStateFlow()

    val localTags: StateFlow<List<String>> = userPreferences.mutedTags.asPrefState(emptyList())

    /** 键形式为 `type:id`（`illust:123` / `novel:456`），与卡片长按屏蔽写入一致。 */
    val localBlockedWorks: StateFlow<Set<String>> = userPreferences.blockedTargets.asPrefState(emptySet())

    /** 纯本地屏蔽画师映射（userId -> userName），不消耗官方拉黑名额。 */
    val localBlockedUsers: StateFlow<Map<Long, String>> = userPreferences.blockedUsers.asPrefState(emptyMap())

    val filterSpamComments: StateFlow<Boolean> = userPreferences.filterSpamComments.asPrefState(false)

    val commentFilterRules: StateFlow<List<String>> = userPreferences.commentFilterRules.asPrefState(emptyList())

    private fun <T> Flow<T>.asPrefState(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initial)

    private fun launchPrefSafe(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(e.message.orEmpty()), MessageType.ERROR))
            }
        }
    }

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _serverError = MutableStateFlow(false)
    val serverError = _serverError.asStateFlow()
    private var loadJob: Job? = null

    init {
        load()
    }

    fun load() {
        local.refreshFilters()
        loadJob?.cancel()
        val connected = favorites.connectionCheck()
        loadJob = viewModelScope.launch {
            _isLoading.value = true
            _serverError.value = false
            try {
                val history = pixivRepository.api.getMutedHistory()
                ensureActive()
                if (connected()) {
                    _mutedUsers.value = history.mute_users.orEmpty()
                    _mutedTags.value = history.mute_tags.orEmpty()
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                if (connected()) _serverError.value = true
            } finally {
                _isLoading.value = false
            }
        }
    }

    private fun remove(target: FilterTarget, message: Int, label: String? = null) {
        launchPrefSafe {
            val result = local.filter(target, false) ?: return@launchPrefSafe
            val args = if (target == FilterTarget.AllTags) listOf(result.count) else listOfNotNull(label)
            sendMessage(
                UiMessage(
                    res = message,
                    args = args,
                    type = MessageType.INFO,
                    actionRes = CoreR.string.core_action_undo,
                    onAction = { launchPrefSafe(result.undo) },
                ),
            )
        }
    }

    fun addLocalTag(tag: String) = launchPrefSafe { local.filter(FilterTarget.Tag(tag), true) }

    fun removeLocalTag(tag: String) = remove(FilterTarget.Tag(tag), R.string.blocked_tag_removed_msg, tag)

    fun clearLocalTags() = remove(FilterTarget.AllTags, R.string.blocked_tags_cleared_msg)

    fun removeLocalBlockedWork(key: String) = remove(FilterTarget.Work(key), R.string.blocked_work_unblocked_msg)

    fun removeLocalBlockedUser(userId: Long) = remove(FilterTarget.Author(userId), R.string.user_local_unblocked)

    fun setFilterSpamComments(enabled: Boolean) = launchPrefSafe { userPreferences.setFilterSpamComments(enabled) }

    fun addCommentFilterRule(rule: String) = launchPrefSafe { local.filter(FilterTarget.Comment(rule), true) }

    fun removeCommentFilterRule(rule: String) = remove(FilterTarget.Comment(rule), R.string.blocked_rule_removed_msg, rule)
}
