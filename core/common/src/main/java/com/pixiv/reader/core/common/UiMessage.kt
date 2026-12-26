package com.pixiv.reader.core.common

import androidx.annotation.StringRes

data class UiMessage(
    @param:StringRes val res: Int,
    override val args: List<Any> = emptyList(),
    override val type: MessageType = MessageType.INFO,
    @param:StringRes override val actionRes: Int? = null,
    override val onAction: (() -> Unit)? = null,
) : ResourceNotice<Int> {
    override val text get() = res
}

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
