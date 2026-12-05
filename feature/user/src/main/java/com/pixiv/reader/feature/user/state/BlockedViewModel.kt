package com.pixiv.reader.feature.user.state

import androidx.lifecycle.viewModelScope
import com.pixiv.api.model.BlockSaveRequest
import com.pixiv.api.model.MuteTag
import com.pixiv.api.model.MuteUser
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.datastore.UserPreferences
import com.pixiv.reader.core.network.message.MessageViewModel
import com.pixiv.reader.core.network.session.PixivRepository
import com.pixiv.reader.feature.user.R
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * 屏蔽分两套体系：服务端（getMutedHistory / saveBlock）与本地推荐过滤（UserPreferences.mutedTags）。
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
        viewModelScope.launch { runCatching { userPreferences.block() } }
    }

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _isLoading.value = true
            runCatching { pixivRepository.api.getMutedHistory() }
                .onSuccess { history ->
                    _mutedUsers.value = history.mute_users.orEmpty()
                    _mutedTags.value = history.mute_tags.orEmpty()
                }
                .onFailure { sendMessage(UiMessage(R.string.blocked_load_failed, listOf(it.message ?: ""))) }
            _isLoading.value = false
        }
    }

    // ── 本地过滤标签 ──

    /** 原子追加：读改写会覆盖并发写入或未订阅时的初始空列表。 */
    fun addLocalTag(tag: String) {
        val t = tag.trim()
        if (t.isNotBlank()) launchPrefSafe { addMutedTag(t) }
    }

    fun removeLocalTag(tag: String) = launchPrefSafe { removeMutedTag(tag) }

    fun clearLocalTags() = launchPrefSafe { setMutedTags(emptyList()) }

    // ── 本地屏蔽作品（就地屏蔽） ──

    fun removeLocalBlockedWork(key: String) {
        val parts = key.split(':')
        if (parts.size != 2) return
        val id = parts[1].toLongOrNull() ?: return
        launchPrefSafe { removeBlockedTarget(parts[0], id) }
    }

    fun removeLocalBlockedUser(userId: Long) = launchPrefSafe { removeBlockedUser(userId) }

    fun setFilterSpamComments(enabled: Boolean) = launchPrefSafe { setFilterSpamComments(enabled) }

    fun addCommentFilterRule(rule: String) {
        val r = rule.trim()
        if (r.isNotBlank()) launchPrefSafe { addCommentFilterRule(r) }
    }

    fun removeCommentFilterRule(rule: String) = launchPrefSafe { removeCommentFilterRule(rule) }

    fun unblockUser(muted: MuteUser) {
        val uid = muted.user?.id ?: return
        viewModelScope.launch {
            val token = pixivRepository.csrfToken()
            if (token.isNullOrBlank()) {
                sendMessage(UiMessage(R.string.blocked_csrf_unavailable))
                return@launch
            }
            runCatching {
                pixivRepository.webApi.saveBlock(
                    token,
                    BlockSaveRequest(user_id = uid.toString(), action = "unblock"),
                )
            }.onSuccess {
                _mutedUsers.value = _mutedUsers.value.filterNot { it.user?.id == uid }
                sendMessage(UiMessage(R.string.blocked_unblocked))
            }.onFailure {
                sendMessage(UiMessage(CoreR.string.core_msg_action_failed, listOf(it.message ?: "")))
            }
        }
    }
}
