package com.pixiv.reader.core.ui.state

import com.pixiv.reader.core.interaction.WorkRelations
import com.pixiv.reader.core.interaction.RelationControls
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.pixiv.reader.core.common.MessageType
import com.pixiv.reader.core.common.R as CoreR
import com.pixiv.reader.core.common.UiMessage
import com.pixiv.reader.core.common.runNotified
import com.pixiv.reader.core.common.feedbackFailure
import com.pixiv.reader.core.ui.component.feedback.messageId
import com.pixiv.reader.core.ui.component.feedback.LibraryEdits
import com.pixiv.reader.shared.design.androidResourceId
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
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
}
