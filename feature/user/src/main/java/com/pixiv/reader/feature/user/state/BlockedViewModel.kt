package com.pixiv.reader.feature.user.state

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

    private fun launchPrefSafe(block: suspend UserPreferences.() -> Unit) {
        viewModelScope.launch {
            try {
                userPreferences.block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(e.message.orEmpty()), MessageType.ERROR))
            }
        }
    }

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private val _serverError = MutableStateFlow<String?>(null)
    val serverError: StateFlow<String?> = _serverError.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _isLoading.value = true
            _serverError.value = null
            runCatching { pixivRepository.api.getMutedHistory() }
                .onSuccess { history ->
                    _mutedUsers.value = history.mute_users.orEmpty()
                    _mutedTags.value = history.mute_tags.orEmpty()
                }
                .onFailure {
                    _serverError.value = it.message.orEmpty().ifBlank { "load_failed" }
                }
            _isLoading.value = false
        }
    }

    // ── 本地过滤标签 ──

    /** 原子追加：读改写会覆盖并发写入或未订阅时的初始空列表。 */
    fun addLocalTag(tag: String) {
        val t = tag.trim()
        if (t.isNotBlank()) launchPrefSafe { addMutedTag(t) }
    }

    fun removeLocalTag(tag: String) {
        viewModelScope.launch {
            runCatching { userPreferences.removeMutedTag(tag) }.onSuccess {
                sendMessage(
                    UiMessage(
                        res = R.string.blocked_tag_removed_msg,
                        args = listOf(tag),
                        type = MessageType.INFO,
                        actionRes = CoreR.string.core_action_undo,
                        onAction = { launchPrefSafe { addMutedTag(tag) } },
                    ),
                )
            }
        }
    }

    fun clearLocalTags() {
        launchPrefSafe {
            val removed = clearMutedTags()
            if (removed.isEmpty()) return@launchPrefSafe
            sendMessage(
                UiMessage(
                    res = R.string.blocked_tags_cleared_msg,
                    args = listOf(removed.size),
                    type = MessageType.INFO,
                    actionRes = CoreR.string.core_action_undo,
                    onAction = { launchPrefSafe { restoreMutedTags(removed) } },
                ),
            )
        }
    }

    // ── 本地屏蔽作品 / 画师 ──

    fun removeLocalBlockedWork(key: String) {
        val parts = key.split(':')
        if (parts.size != 2) return
        val id = parts[1].toLongOrNull() ?: return
        viewModelScope.launch {
            runCatching { userPreferences.removeBlockedTarget(parts[0], id) }.onSuccess {
                sendMessage(
                    UiMessage(
                        res = R.string.blocked_work_unblocked_msg,
                        type = MessageType.INFO,
                        actionRes = CoreR.string.core_action_undo,
                        onAction = { launchPrefSafe { addBlockedTarget(parts[0], id) } },
                    ),
                )
            }
        }
    }

    fun removeLocalBlockedUser(userId: Long) {
        val previousName = localBlockedUsers.value[userId].orEmpty()
        viewModelScope.launch {
            runCatching { userPreferences.removeBlockedUser(userId) }.onSuccess {
                sendMessage(
                    UiMessage(
                        res = R.string.user_local_unblocked,
                        type = MessageType.INFO,
                        actionRes = CoreR.string.core_action_undo,
                        onAction = { launchPrefSafe { addBlockedUser(userId, previousName) } },
                    ),
                )
            }
        }
    }

    fun setFilterSpamComments(enabled: Boolean) = launchPrefSafe { setFilterSpamComments(enabled) }

    fun addCommentFilterRule(rule: String) {
        val r = rule.trim()
        if (r.isNotBlank()) launchPrefSafe { addCommentFilterRule(r) }
    }

    fun removeCommentFilterRule(rule: String) {
        viewModelScope.launch {
            runCatching { userPreferences.removeCommentFilterRule(rule) }.onSuccess {
                sendMessage(
                    UiMessage(
                        res = R.string.blocked_rule_removed_msg,
                        args = listOf(rule),
                        type = MessageType.INFO,
                        actionRes = CoreR.string.core_action_undo,
                        onAction = { launchPrefSafe { addCommentFilterRule(rule) } },
                    ),
                )
            }
        }
    }
}
