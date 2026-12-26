package com.pixiv.reader.core.ui.state

import com.pixiv.reader.core.interaction.WorkRelations
import com.pixiv.reader.core.interaction.RelationControls
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.ToggleUiState
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.runNotified
import com.pixiv.reader.core.common.feedbackFailure
import com.pixiv.reader.core.ui.component.feedback.messageId
import com.pixiv.reader.core.ui.component.feedback.LibraryEdits
import com.pixiv.reader.shared.design.androidResourceId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch

/**
 * 带操作通知通道的 ViewModel 基类：Channel(BUFFERED) + receiveAsFlow。
 * UI 侧配合 core:ui 的 `UiMessageEffect` 收集显示到 NotificationHost。
 */
abstract class MessageViewModel : ViewModel() {

    private val _message = Channel<UiMessage>(Channel.BUFFERED)

    val message: Flow<UiMessage> = _message.receiveAsFlow()

    /** 缓冲满时挂起等待。 */
    protected suspend fun sendMessage(message: UiMessage) = _message.send(message)

    /** 非挂起，缓冲满则丢弃（不可挂起的回调里用）。 */
    protected fun trySendMessage(message: UiMessage) = _message.trySend(message)

    protected suspend fun notifyFailure(failure: Throwable, custom: ((Throwable) -> UiMessage)? = null) {
        val kind = failure.feedbackFailure() ?: return
        val message = custom?.invoke(failure)
            ?: kind.messageId()?.let { UiMessage(it.androidResourceId(), type = MessageType.ERROR) }
            ?: UiMessage(CoreR.string.core_msg_action_failed, listOf(failure.message.orEmpty()), MessageType.ERROR)
        sendMessage(message)
    }

    protected fun relationControls(relations: WorkRelations) = RelationControls(
        viewModelScope, relations,
        failure = { viewModelScope.launch { notifyFailure(it) } },
        notify = { notice ->
            val message = UiMessage(
                notice.text.androidResourceId(), notice.args, notice.type, notice.actionRes?.androidResourceId(), notice.onAction,
            )
            viewModelScope.launch { sendMessage(message) }
        },
    )

    protected val libraryEdits by lazy {
        LibraryEdits(launch = { action ->
            viewModelScope.launch {
                runNotified(onFailure = { notifyFailure(it) }, action = action)
            }
        }) { message, args, undo ->
            sendMessage(UiMessage(message.androidResourceId(), args, actionRes = CoreR.string.core_action_undo, onAction = undo))
        }
    }

    protected fun runActionNotified(
        inFlight: MutableStateFlow<Boolean>,
        successRes: Int?,
        onSuccess: () -> Unit = {},
        isCurrent: () -> Boolean = { true },
        action: suspend () -> Result<Unit>,
    ) {
        if (inFlight.value || !isCurrent()) return
        inFlight.value = true
        viewModelScope.launch {
            try {
                if (!isCurrent()) return@launch
                val result = try {
                    action()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Result.failure(e)
                }
                if (!isCurrent()) return@launch
                result.onSuccess {
                    onSuccess()
                    successRes?.let { sendMessage(UiMessage(it, type = MessageType.SUCCESS)) }
                }.onFailure { notifyFailure(it) }
            } finally {
                if (isCurrent()) inFlight.value = false
            }
        }
    }

    /** 目标随双栏切换。只采集目标对应的状态，避免旧页请求发布到新页。 */
    protected fun observeToggle(
        target: Flow<Long?>,
        overrides: StateFlow<Map<Long, ToggleUiState>>,
        state: MutableStateFlow<ToggleUiState>,
    ) {
        viewModelScope.launch {
            combine(target, overrides) { id, rows -> id to id?.let(rows::get) }
                .distinctUntilChanged()
                .collect { (_, value) -> if (value != null) state.value = value }
        }
    }

    /**
     * 布尔开关骨架（[ToggleUiState]）：进行中立即展示目标乐观态并防连点，成功落终态并按方向发文案，
     * 失败回滚原终态并发送 [failedMessage]（null = 默认 action_failed + 原因）。
     */
    protected fun runToggle(
        state: MutableStateFlow<ToggleUiState>,
        addedRes: Int?,
        removedRes: Int?,
        failedMessage: ((Throwable) -> UiMessage)? = null,
        isCurrent: () -> Boolean = { true },
        action: suspend (target: Boolean) -> Result<Unit>,
    ) {
        if (state.value.inFlight || !isCurrent()) return
        val target = !state.value.isOn
        state.value = if (target) ToggleUiState.TURNING_ON else ToggleUiState.TURNING_OFF
        viewModelScope.launch {
            val result = try {
                action(target)
            } catch (e: CancellationException) {
                if (isCurrent()) state.value = if (target) ToggleUiState.OFF else ToggleUiState.ON
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (!isCurrent()) return@launch
            result.onSuccess {
                state.value = if (target) ToggleUiState.ON else ToggleUiState.OFF
                val successRes = if (target) addedRes else removedRes
                successRes?.let { sendMessage(UiMessage(it, type = MessageType.SUCCESS)) }
            }.onFailure {
                state.value = if (target) ToggleUiState.OFF else ToggleUiState.ON
                notifyFailure(it, failedMessage)
            }
        }
    }
}
