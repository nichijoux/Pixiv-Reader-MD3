package com.pixiv.reader.core.common

import androidx.annotation.StringRes

data class UiMessage(
    @param:StringRes val res: Int,
    val args: List<Any> = emptyList(),
    val type: MessageType = MessageType.INFO,
    @param:StringRes val actionRes: Int? = null,
    val onAction: (() -> Unit)? = null,
)

fun loadFailureMessage(
    failure: Throwable,
    @StringRes reasonRes: Int,
    @StringRes fallbackRes: Int,
): UiMessage {
    failure.cancellationCause()?.let { throw it }
    return failure.message?.takeIf { it.isNotBlank() }
        ?.let { UiMessage(reasonRes, listOf(it), MessageType.ERROR) }
        ?: UiMessage(fallbackRes, type = MessageType.ERROR)
}
